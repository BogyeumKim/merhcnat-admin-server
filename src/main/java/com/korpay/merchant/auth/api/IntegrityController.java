package com.korpay.merchant.auth.api;

import com.korpay.merchant.auth.api.dto.IntegrityAttestRequest;
import com.korpay.merchant.auth.api.dto.IntegrityAttestResponse;
import com.korpay.merchant.auth.api.dto.IntegrityNonceRequest;
import com.korpay.merchant.auth.api.dto.IntegrityNonceResponse;
import com.korpay.merchant.auth.application.DeviceIntegrityService;
import com.korpay.merchant.auth.application.IntegrityNonce;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 기기 무결성 검증 API. 앱은 로그인 직전에 nonce 를 받아 플랫폼 무결성 토큰에 넣는다(Bearer 불필요). */
@RestController
@RequiredArgsConstructor
@Slf4j
public class IntegrityController {

	private final DeviceIntegrityService integrityService;

	/** 일회용 nonce 발급 */
	@PostMapping(value = "/api/auth/integrity/nonce", consumes = MediaType.APPLICATION_JSON_VALUE)
	public IntegrityNonceResponse issueNonce(@Valid @RequestBody IntegrityNonceRequest request) {
		log.info("Integrity nonce received");

		IntegrityNonce nonce = integrityService.issueNonce(request.getDeviceId());

		return IntegrityNonceResponse.from(nonce);
	}

	/** iOS App Attest 키 등록(키마다 한 번, nonce 는 위 API 로 받는다) */
	@PostMapping(value = "/api/auth/integrity/attest", consumes = MediaType.APPLICATION_JSON_VALUE)
	public IntegrityAttestResponse attest(@Valid @RequestBody IntegrityAttestRequest request) {
		log.info("Integrity attest received");

		boolean attested = integrityService.attest(request.toCommand());

		return IntegrityAttestResponse.from(attested);
	}
}
