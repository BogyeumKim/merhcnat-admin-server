package com.korpay.merchant.auth.domain.model;

import com.korpay.merchant.auth.infrastructure.biometric.BiometricProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import lombok.experimental.UtilityClass;

/** 테스트용 기기 키: 앱(Secure Enclave / Keystore)이 하는 일을 흉내 내 키를 만들고 챌린지 클레임을 JWS(ES256)로 서명한다 */
@UtilityClass
public class BiometricTestKeys {

	/** application.yaml 과 같은 값(테스트 서비스 조립용) */
	public final BiometricProperties PROPS = new BiometricProperties(120, "merchant-api", "korpay-merchant-app", 300, 300);

	public KeyPair ecKeyPair(String curve) {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
			generator.initialize(new ECGenParameterSpec(curve));
			return generator.generateKeyPair();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	public KeyPair p256() {
		return ecKeyPair("secp256r1");
	}

	/** 공개키 SPKI base64url */
	public String publicKey(KeyPair pair) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(pair.getPublic().getEncoded());
	}

	/** 앱이 하는 그대로: 서버가 준 클레임 + iat 를 ES256(typ JWT)으로 서명한 JWS compact */
	public String jws(KeyPair pair, BiometricSigningClaims claims, Instant iat) {
		return sign(pair, new JWSHeader.Builder(JWSAlgorithm.ES256).type(JOSEObjectType.JWT).build(), claimsSet(claims, iat).build());
	}

	/** 서버가 준 클레임 + iat (변조 테스트용으로 고쳐 쓸 수 있게 빌더로) */
	public JWTClaimsSet.Builder claimsSet(BiometricSigningClaims claims, Instant iat) {
		return new JWTClaimsSet.Builder()
				.claim("nonce", claims.getNonce())
				.audience(claims.getAud())
				.claim("azp", claims.getAzp())
				.claim("purpose", claims.getPurpose())
				.claim("dih", claims.getDih())
				.issueTime(Date.from(iat));
	}

	/** 임의 헤더·클레임으로 ES256 서명 */
	public String sign(KeyPair pair, JWSHeader header, JWTClaimsSet claims) {
		try {
			SignedJWT jwt = new SignedJWT(header, claims);
			jwt.sign(new ECDSASigner((ECPrivateKey) pair.getPrivate()));
			return jwt.serialize();
		} catch (JOSEException e) {
			throw new IllegalStateException(e);
		}
	}
}
