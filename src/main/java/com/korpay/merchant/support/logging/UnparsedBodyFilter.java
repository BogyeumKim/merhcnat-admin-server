package com.korpay.merchant.support.logging;

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.zalando.logbook.BodyFilter;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Logbook 본문 필터: JSON 이 아니거나 깨진 본문은 필드 마스킹(json-body-fields)이 안 되므로 통째로 표식으로 바꾼다
 * (비밀번호 원문이 남지 않게).
 */
@Component
@RequiredArgsConstructor
class UnparsedBodyFilter implements BodyFilter {

	static final String NON_JSON = "<non-json body omitted>";
	/** JSON 문자열 리터럴로 둔다: 뒤이어 도는 Logbook JSON 필드 필터·압축이 파싱 경고를 남기지 않게 */
	static final String INVALID_JSON = "\"<invalid json body omitted>\"";

	private final JsonMapper jsonMapper;

	@Override
	public String filter(@Nullable String contentType, String body) {
		if (body.isEmpty()) {
			return body;
		}
		if (contentType == null || !contentType.toLowerCase(Locale.ROOT).contains("json")) {
			return NON_JSON;
		}
		return isValidJson(body) ? body : INVALID_JSON;
	}

	private boolean isValidJson(String body) {
		try {
			jsonMapper.readTree(body);
			return true;
		} catch (JacksonException _) {
			return false;
		}
	}
}
