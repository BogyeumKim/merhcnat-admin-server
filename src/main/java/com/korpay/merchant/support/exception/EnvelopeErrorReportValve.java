package com.korpay.merchant.support.exception;

import com.korpay.merchant.support.api.ErrorResponse;
import com.korpay.merchant.support.web.SecurityHeaders;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ErrorReportValve;
import org.apache.coyote.ActionCode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tomcat 이 Spring 에 넘기기 전에 거부한 요청(잘못된 헤더·요청 줄 등)의 오류 응답을 서버 버전이 든 HTML 대신 ErrorResponse JSON 으로 쓴다
 * (Tomcat JsonErrorReportValve 와 같은 절차).
 */
public class EnvelopeErrorReportValve extends ErrorReportValve {

	private final JsonMapper jsonMapper;

	public EnvelopeErrorReportValve(JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
		setShowReport(false);
		setShowServerInfo(false);
	}

	@Override
	protected void report(Request request, Response response, Throwable throwable) {
		int status = response.getStatus();
		if (status < 400 || response.getContentWritten() > 0 || !response.setErrorReported()) {
			return; // 성공 응답이거나 이미 본문을 쓴 응답(Spring 이 처리한 오류)은 건드리지 않는다
		}
		AtomicBoolean ioAllowed = new AtomicBoolean(false);
		response.getCoyoteResponse().action(ActionCode.IS_IO_ALLOWED, ioAllowed);
		if (!ioAllowed.get()) {
			return;
		}
		CommonErrorCode errorCode = CommonErrorCode.fromStatus(status);
		try {
			SecurityHeaders.apply(response);
			response.setContentType("application/problem+json");
			response.setCharacterEncoding(StandardCharsets.UTF_8);
			Writer writer = response.getReporter();
			if (writer != null) {
				writer.write(jsonMapper.writeValueAsString(ErrorResponse.of(errorCode, status)));
				response.finishResponse();
			}
		} catch (IOException | IllegalStateException e) {
			// 연결이 이미 끊긴 경우 등: 더 할 수 있는 것이 없다(기본 밸브와 동일하게 무시)
		}
	}
}
