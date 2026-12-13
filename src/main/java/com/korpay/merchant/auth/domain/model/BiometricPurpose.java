package com.korpay.merchant.auth.domain.model;

/** 생체 서명 챌린지의 용도. 다른 용도로 발급한 챌린지는 받지 않는다(재사용·용도 바꿔치기 방지) */
public enum BiometricPurpose {

	/** 로그인 후 생체 키 등록(Bearer 필요) */
	ENROLL,

	/** 생체 로그인(비인증) */
	LOGIN
}
