package com.korpay.merchant.user.domain.model;

import com.korpay.merchant.user.domain.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

/**
 * 사용자(회사 운영 user 테이블): 계정 상태·비밀번호 판단. 상태 변경(오류 횟수·비밀번호)은 원자성을 위해
 * {@link UserRepository} 의 조건부 UPDATE 로 한다.
 */
@Getter
@Builder(builderMethodName = "with", buildMethodName = "create")
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class User {

	private final String userId;

	/** {@link PasswordHash} 로 만든 해시 */
	private final @Nullable String password;

	/** 0: TOTP, 1: 이메일, 2: SMS (1·2 는 {@link LoginType#MESSAGE}) */
	private final @Nullable Integer loginTypeCode;

	private final @Nullable Integer userType;

	/** id/pw·OTP 오류 누적 횟수 */
	private final int passwordFailCount;

	/** 카카오/SMS 인증번호 수신 번호 */
	private final @Nullable String phoneNumber;

	/** 이메일 인증번호 수신 주소 */
	private final @Nullable String email;

	private final @Nullable String totpSecret;

	/** 마지막 비밀번호 변경 시각(기록이 없으면 null) */
	private final @Nullable LocalDateTime lastChangePw;

	/** 이전 비밀번호 최대 3개(최신순, 빈 칸 제외) */
	private final List<String> oldPasswords;

	/** 이용 상태(사용/정지/삭제). 코드표에 없거나 NULL 이면 null */
	private final @Nullable UseType useType;

	/** 발급받은 임시비밀번호인지(변경 전에는 로그인 완료 불가) */
	private final boolean tempPassword;

	public boolean isSuspended() {
		return useType == UseType.SUSPENDED;
	}

	public boolean isDeleted() {
		return useType == UseType.DELETED;
	}

	/** 사용 상태인지. 코드표에 없거나 NULL 이면 사용이 아니다 */
	public boolean isActive() {
		return useType == UseType.ACTIVE;
	}

	/** 휴대폰 번호가 있는지(공백만 있으면 없음) */
	public boolean hasPhone() {
		return phoneNumber != null && !phoneNumber.isBlank();
	}

	/** 이메일이 있는지(공백만 있으면 없음) */
	public boolean hasEmail() {
		return email != null && !email.isBlank();
	}

	/** 누적 오류가 한도 이상이면 잠금(올바른 비밀번호·OTP 여도 거부) */
	public boolean isLocked(int maxFailCount) {
		return passwordFailCount >= maxFailCount;
	}

	/** 입력한 원문의 해시가 저장된 비밀번호와 같은지 */
	public boolean passwordMatches(String raw) {
		String hashed = PasswordHash.of(raw);
		return sameHash(hashed, password);
	}

	/** 재사용 금지: 현재 또는 이전 비밀번호(최근 3개)와 같으면 true */
	public boolean passwordReused(String raw) {
		String hashed = PasswordHash.of(raw);
		return sameHash(hashed, password) || oldPasswords.stream().anyMatch(oldHash -> sameHash(hashed, oldHash));
	}

	/** 상수 시간 비교(String.equals 는 응답 시간으로 값이 드러날 수 있다) */
	private static boolean sameHash(String hashed, @Nullable String stored) {
		if (stored == null) {
			return false;
		}
		byte[] left = hashed.getBytes(StandardCharsets.UTF_8);
		byte[] right = stored.getBytes(StandardCharsets.UTF_8);
		return MessageDigest.isEqual(left, right);
	}

	/** 마지막 변경 후 expireDays 일이 지났는지(변경 기록이 없으면 만료 아님) */
	public boolean isPasswordExpired(LocalDateTime now, int expireDays) {
		return lastChangePw != null && lastChangePw.plusDays(expireDays).isBefore(now);
	}

	/** 로그인 완료 전에 비밀번호 변경이 필요한 이유(임시비밀번호가 만료보다 우선). 필요 없으면 empty */
	public Optional<PasswordChangeReason> passwordChangeReason(LocalDateTime now, int expireDays) {
		if (tempPassword) {
			return Optional.of(PasswordChangeReason.TEMP_PASSWORD);
		}
		if (isPasswordExpired(now, expireDays)) {
			return Optional.of(PasswordChangeReason.PASSWORD_EXPIRED);
		}
		return Optional.empty();
	}

	/** 인증 유형. 지원하지 않는 코드면 empty */
	public Optional<LoginType> loginType() {
		return LoginType.fromCode(loginTypeCode);
	}

	/** 카카오/SMS/이메일 인증 계정인지(생체·본인 확인 인증번호를 쓸 수 있는 유형) */
	public boolean usesMessageLogin() {
		return loginType().filter(type -> type == LoginType.MESSAGE).isPresent();
	}
}
