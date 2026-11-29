package com.app.demo.global.logging;

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.zalando.logbook.BodyFilter;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Logbook 본문 필터: 필드 단위로 가릴 수 없는 본문은 통째로 남기지 않는다.
 * logbook.obfuscate.json-body-fields 는 올바른 JSON 에만 적용되므로, JSON 이 아닌 본문(text·form 등)이나
 * 문법이 깨진 JSON 은 비밀번호가 원문으로 남을 수 있다. 이 API 는 JSON 만 받으므로 그런 본문은 표식으로 바꿔 기록한다.
 * (Logbook 은 등록된 BodyFilter 빈을 모두 함께 적용한다)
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
