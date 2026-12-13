package com.korpay.merchant.support.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.korpay.merchant.appstatus.domain.exception.AppStatusErrorCode;
import com.korpay.merchant.auth.domain.exception.AuthErrorCode;
import com.korpay.merchant.merchant.domain.exception.MerchantErrorCode;
import com.korpay.merchant.notice.domain.exception.NoticeErrorCode;
import com.korpay.merchant.notification.domain.exception.NotificationErrorCode;
import com.korpay.merchant.user.domain.exception.UserErrorCode;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * HTTP status 체계 고정: status 는 앱의 공통 행동만 나눈다.
 * 비즈니스 오류 400 / 인증·세션 401 / 업데이트 필요 403 / 점검·장애 503. 구체적인 화면은 code 로 분기한다.
 */
class ErrorCodeStatusSchemeTest {

	@Test
	@DisplayName("인증·사용자 맥락의 비즈니스 오류는 400 또는 401 만 쓴다")
	void businessErrorsUseOnly400Or401() {
		Stream<ErrorCode> business = Stream.of(AuthErrorCode.values(), UserErrorCode.values(), MerchantErrorCode.values(),
				NotificationErrorCode.values(), NoticeErrorCode.values())
				.flatMap(Arrays::stream);

		assertThat(business.map(ErrorCode::getStatus))
				.allMatch(status -> status == HttpStatus.BAD_REQUEST || status == HttpStatus.UNAUTHORIZED);
	}

	@Test
	@DisplayName("업데이트 필요는 403, 점검은 503")
	void appStatusErrors() {
		assertThat(AppStatusErrorCode.UPDATE_REQUIRED.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
		assertThat(AppStatusErrorCode.MAINTENANCE.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
	}

	@Test
	@DisplayName("403 은 업데이트 필요(UPDATE_REQUIRED)와 역할 권한 없음(FORBIDDEN) 둘뿐이고 앱은 code 로 구분한다")
	void forbiddenCodes() {
		Stream<ErrorCode> all = Stream.of(AuthErrorCode.values(), UserErrorCode.values(), MerchantErrorCode.values(),
				NotificationErrorCode.values(), NoticeErrorCode.values(), AppStatusErrorCode.values(), CommonErrorCode.values()).flatMap(Arrays::stream);

		assertThat(all.filter(code -> code.getStatus() == HttpStatus.FORBIDDEN).map(ErrorCode::getCode))
				.containsExactlyInAnyOrder("UPDATE_REQUIRED", "FORBIDDEN");
	}

	@Test
	@DisplayName("426 같은 특수 status 는 쓰지 않는다")
	void noSpecialStatuses() {
		Stream<ErrorCode> all = Stream.of(AuthErrorCode.values(), UserErrorCode.values(), MerchantErrorCode.values(),
				NotificationErrorCode.values(), NoticeErrorCode.values(), AppStatusErrorCode.values(), CommonErrorCode.values()).flatMap(Arrays::stream);

		assertThat(all.map(code -> code.getStatus().value()))
				.doesNotContain(409, 423, 426, 429);
	}
}
