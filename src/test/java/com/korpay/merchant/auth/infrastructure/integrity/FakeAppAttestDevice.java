package com.korpay.merchant.auth.infrastructure.integrity;

import com.webauthn4j.appattest.DeviceCheckManager;
import com.webauthn4j.converter.AuthenticatorDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.AuthenticatorData;
import com.webauthn4j.data.attestation.authenticator.EC2COSEKey;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.extension.authenticator.RegistrationExtensionAuthenticatorOutput;
import com.webauthn4j.data.extension.authenticator.AuthenticationExtensionAuthenticatorOutput;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.DEROctetString;
import org.bouncycastle.asn1.DERSequence;
import org.bouncycastle.asn1.DERTaggedObject;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.jspecify.annotations.Nullable;

/**
 * 테스트 전용 App Attest 기기: 가짜 루트 → 중간 → 리프(자격 증명 키) 체인과 attestation·assertion CBOR 을 Apple 형식대로 만든다.
 * 서버는 이 가짜 루트만 믿는 DeviceCheckManager 로 검증한다(운영은 Apple 루트).
 */
class FakeAppAttestDevice {

	static final String TEAM_ID = "TEAM123456";
	static final String BUNDLE_ID = "com.example.merchant";
	private static final ASN1ObjectIdentifier NONCE_EXTENSION = new ASN1ObjectIdentifier("1.2.840.113635.100.8.2");
	private static final ObjectConverter CONVERTER = DeviceCheckManager.createObjectConverter();

	private final KeyPair rootKey = ecKey("secp384r1");
	private final KeyPair intermediateKey = ecKey("secp384r1");
	private final KeyPair credentialKey = ecKey("secp256r1");
	private final X509Certificate root;
	private final X509Certificate intermediate;
	private final byte[] keyId;
	private final boolean production;
	private long counter;

	FakeAppAttestDevice(boolean production) {
		this.production = production;
		this.root = certificate("CN=Test App Attest Root", rootKey.getPublic(), "CN=Test App Attest Root", rootKey.getPrivate(), true, null);
		this.intermediate = certificate("CN=Test App Attest CA", intermediateKey.getPublic(), "CN=Test App Attest Root", rootKey.getPrivate(), true, null);
		this.keyId = sha256(uncompressed((ECPublicKey) credentialKey.getPublic()));
	}

	X509Certificate root() {
		return root;
	}

	/** 앱의 generateKey() 결과(표준 base64) */
	String keyId() {
		return Base64.getEncoder().encodeToString(keyId);
	}

	/** attestKey(keyId, SHA256(nonce)) 결과(base64). teamId·bundleId 로 rpIdHash 를 만든다 */
	String attest(String nonce, String teamId, String bundleId) {
		byte[] clientDataHash = sha256(nonce.getBytes(StandardCharsets.UTF_8));
		AAGUID aaguid = new AAGUID(production ? "appattest\0\0\0\0\0\0\0".getBytes(StandardCharsets.US_ASCII)
				: "appattestdevelop".getBytes(StandardCharsets.US_ASCII));
		AttestedCredentialData credential = new AttestedCredentialData(aaguid, keyId, EC2COSEKey.create((ECPublicKey) credentialKey.getPublic(), COSEAlgorithmIdentifier.ES256));
		AuthenticatorData<RegistrationExtensionAuthenticatorOutput> authData =
				new AuthenticatorData<>(rpIdHash(teamId, bundleId), (byte) 0x40, 0, credential);
		byte[] authDataBytes = new AuthenticatorDataConverter(CONVERTER).convert(authData);
		byte[] nonceValue = sha256(concat(authDataBytes, clientDataHash));
		X509Certificate leaf = certificate("CN=Test App Attest Key", credentialKey.getPublic(), "CN=Test App Attest CA",
				intermediateKey.getPrivate(), false, nonceValue);
		Map<String, Object> attestationObject = Map.of(
				"fmt", "apple-appattest",
				"attStmt", Map.of("x5c", List.of(der(leaf), der(intermediate)), "receipt", new byte[] {1, 2, 3}),
				"authData", authDataBytes);
		return Base64.getEncoder().encodeToString(CONVERTER.getCborMapper().writeValueAsBytes(attestationObject));
	}

	/** generateAssertion(keyId, SHA256(nonce)) 결과(base64). 부를 때마다 카운터가 1 오른다 */
	String assertion(String nonce) {
		counter++;
		return assertion(nonce, counter);
	}

	String assertion(String nonce, long signCount) {
		byte[] clientDataHash = sha256(nonce.getBytes(StandardCharsets.UTF_8));
		AuthenticatorData<AuthenticationExtensionAuthenticatorOutput> authData =
				new AuthenticatorData<>(rpIdHash(TEAM_ID, BUNDLE_ID), (byte) 0x00, signCount);
		byte[] authDataBytes = new AuthenticatorDataConverter(CONVERTER).convert(authData);
		byte[] signature = sign(credentialKey.getPrivate(), sha256(concat(authDataBytes, clientDataHash)));
		Map<String, Object> assertion = Map.of("signature", signature, "authenticatorData", authDataBytes);
		return Base64.getEncoder().encodeToString(CONVERTER.getCborMapper().writeValueAsBytes(assertion));
	}

	private static byte[] rpIdHash(String teamId, String bundleId) {
		return sha256((teamId + "." + bundleId).getBytes(StandardCharsets.UTF_8));
	}

	private static X509Certificate certificate(String subject, PublicKey publicKey, String issuer, PrivateKey issuerKey, boolean ca,
			byte @Nullable [] nonce) {
		try {
			Instant now = Instant.now();
			JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(new X500Name(issuer), BigInteger.valueOf(now.toEpochMilli()),
					Date.from(now.minus(1, ChronoUnit.DAYS)), Date.from(now.plus(365, ChronoUnit.DAYS)), new X500Name(subject), publicKey);
			builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(ca));
			if (ca) {
				builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
			}
			if (nonce != null) {
				builder.addExtension(NONCE_EXTENSION, false, new DERSequence(new DERTaggedObject(true, 1, new DEROctetString(nonce))));
			}
			String algorithm = issuerKey.getAlgorithm().equals("EC") ? "SHA384withECDSA" : "SHA256withRSA";
			return new JcaX509CertificateConverter().getCertificate(builder.build(new JcaContentSignerBuilder(algorithm).build(issuerKey)));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private static byte[] der(X509Certificate certificate) {
		try {
			return certificate.getEncoded();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static byte[] sign(PrivateKey key, byte[] data) {
		try {
			Signature signature = Signature.getInstance("SHA256withECDSA");
			signature.initSign(key);
			signature.update(data);
			return signature.sign();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static KeyPair ecKey(String curve) {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
			generator.initialize(new ECGenParameterSpec(curve));
			return generator.generateKeyPair();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static byte[] uncompressed(ECPublicKey key) {
		byte[] x = fixed(key.getW().getAffineX().toByteArray());
		byte[] y = fixed(key.getW().getAffineY().toByteArray());
		return ByteBuffer.allocate(65).put((byte) 0x04).put(x).put(y).array();
	}

	private static byte[] fixed(byte[] value) {
		byte[] out = new byte[32];
		int length = Math.min(value.length, 32);
		System.arraycopy(value, value.length - length, out, 32 - length, length);
		return out;
	}

	private static byte[] concat(byte[] a, byte[] b) {
		return ByteBuffer.allocate(a.length + b.length).put(a).put(b).array();
	}

	static byte[] sha256(byte[] value) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(value);
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
