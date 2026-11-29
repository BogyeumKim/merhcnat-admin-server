package com.app.demo.auth.infrastructure;

import com.app.demo.auth.domain.DeviceIntegrityVerifier;
import com.app.demo.auth.domain.IntegrityProof;
import com.app.demo.auth.domain.IntegrityVerdict;
import org.springframework.stereotype.Component;

/**
 * 실제 검증기가 붙기 전까지 쓰는 임시 구현. 토큰을 판단하지 않고 항상 UNVERIFIED 를 돌려준다(ENFORCE 에서도 통과).
 * 자격 증명이 준비되면 다음 구현으로 바꾸고 이 클래스를 지운다.
 * <ul>
 *   <li>TODO(ANDROID, 우선): Play Integrity 표준 요청(requestHash = 서버 nonce). {@code decodeIntegrityToken}(Google Cloud 서비스 계정)
 *       → requestDetails.requestHash 일치, appIntegrity {@code PLAY_RECOGNIZED}, deviceIntegrity {@code MEETS_DEVICE_INTEGRITY} 확인.
 *       선행: Play Console 앱 생성 → Cloud 프로젝트 생성·Play Integrity API 사용 설정·서비스 계정 JSON 키(저장소 밖)
 *       → Play Console 앱 무결성에서 Cloud 프로젝트 연결 → 내부 테스트 트랙 빌드.</li>
 *   <li>TODO(IOS, 보류): App Attest 는 정품 앱·정품 기기 증명이지 탈옥 탐지가 아니다. 앱 위장 방어가 필요해지면
 *       attestation 인증서 체인(Apple 루트)·nonce 확인 후 keyId 공개키 등록(새 테이블 필요), 이후 로그인은 assertion 서명 확인.
 *       그 전까지 iOS 는 UNVERIFIED(ENFORCE 에서도 통과).</li>
 * </ul>
 */
@Component
class UnverifiedIntegrityVerifier implements DeviceIntegrityVerifier {

	@Override
	public IntegrityVerdict verify(String platform, IntegrityProof proof) {
		return IntegrityVerdict.UNVERIFIED;
	}
}
