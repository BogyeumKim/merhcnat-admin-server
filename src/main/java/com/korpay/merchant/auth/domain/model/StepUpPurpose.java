package com.korpay.merchant.auth.domain.model;

/** 본인 확인(step-up)을 요구하는 작업. 성공 표시는 이 용도로만 한 번 쓸 수 있다 */
public enum StepUpPurpose {
	/** 생체 로그인 키 등록(등록 챌린지 발급) */
	BIO_ENROLL
}
