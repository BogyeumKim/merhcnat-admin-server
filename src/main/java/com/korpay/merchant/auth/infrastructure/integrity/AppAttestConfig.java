package com.korpay.merchant.auth.infrastructure.integrity;

import com.webauthn4j.anchor.TrustAnchorRepository;
import com.webauthn4j.appattest.DeviceCheckManager;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.verifier.attestation.trustworthiness.certpath.DefaultCertPathTrustworthinessVerifier;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.TrustAnchor;
import java.security.cert.X509Certificate;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

/** App Attest 검증기(webauthn4j DeviceCheckManager). Apple App Attestation Root CA(src/main/resources/integrity) 하나만 믿는다 */
@Configuration
public class AppAttestConfig {

	private static final String APPLE_ROOT = "integrity/apple-app-attest-root-ca.pem";

	@Bean
	public DeviceCheckManager appAttestManager(AppAttestProperties props) {
		return newManager(loadAppleRoot(), props.getEnvironment() == AppAttestProperties.AppAttestEnvironment.PRODUCTION);
	}

	/** root 만 믿고, production 이면 aaguid "appattest", 아니면 "appattestdevelop" 만 받는다. 테스트는 테스트 전용 루트로 만든다 */
	public static DeviceCheckManager newManager(X509Certificate root, boolean production) {
		DeviceCheckManager manager = new DeviceCheckManager(new DefaultCertPathTrustworthinessVerifier(trustOnly(root)));
		manager.getAttestationDataValidator().setProduction(production);
		return manager;
	}

	private static TrustAnchorRepository trustOnly(X509Certificate root) {
		Set<TrustAnchor> anchors = Set.of(new TrustAnchor(root, null));
		return new TrustAnchorRepository() {
			@Override
			public Set<TrustAnchor> find(AAGUID aaguid) {
				return anchors;
			}

			@Override
			public Set<TrustAnchor> find(byte[] attestationCertificateKeyIdentifier) {
				return anchors;
			}
		};
	}

	private static X509Certificate loadAppleRoot() {
		try (InputStream in = new ClassPathResource(APPLE_ROOT).getInputStream()) {
			return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (CertificateException e) {
			throw new IllegalStateException("Apple App Attest 루트 인증서를 읽을 수 없습니다", e);
		}
	}
}
