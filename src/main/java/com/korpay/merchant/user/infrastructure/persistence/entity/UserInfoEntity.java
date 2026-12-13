package com.korpay.merchant.user.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** user_info 테이블 매핑(전체 컬럼). 래퍼 타입이라 insert 때 null 은 건너뛰고 DB 기본값이 들어간다. */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@NoArgsConstructor(access = AccessLevel.PRIVATE) // MyBatis 가 no-arg 로 만든 뒤 필드 리플렉션으로 채운다
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@TableName("user_info")
public class UserInfoEntity {

	@TableId(value = "user_id", type = IdType.INPUT)
	private String userId;

	// 알림 설정
	private Boolean pushEnabled;
	private Boolean pushNoticeEnabled;
	private Boolean pushTransactionEnabled;
	private Boolean pushSettlementEnabled;

	// 등록 기기
	private String deviceId;
	private String deviceSecretHash;
	private String bioKeyId;
	private String bioPublicKey;
	private String bioPlatform;
	private LocalDateTime bioRegisteredAt;
	private LocalDateTime bioLastUsedAt;
	private String devicePlatform;
	private String osVersion;
	private String deviceModel;
	private String appVersion;
	private String expoPushToken;
	private LocalDateTime expoPushTokenUpdatedAt;

	// 분석(Firebase Analytics) 사용자 ID: 사용자마다 고정된 무작위 UUID v4
	private String analyticsId;

	// 인증 진행 상태
	private LocalDateTime lastLoginAt;
	private LocalDateTime lockedAt;
	private Long lastTotpStep;
	private String mfaJti;
	private LocalDateTime mfaExpiresAt;
	private String otpCodeHash;
	private String otpChannel;
	private LocalDateTime otpExpiresAt;
	private LocalDateTime otpSentAt;
	private String lastOtpChannel;
	private Integer otpSendCount;
}
