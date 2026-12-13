package com.korpay.merchant.support.exception;

import com.korpay.merchant.support.api.ErrorResponseWriter;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 서블릿 오류 페이지(/error, 컨트롤러 밖 sendError — 예: Tomcat 이 거부한 TRACE)를 ErrorResponse 로 쓴다(Boot 기본 BasicErrorController 대체).
 * Accept 와 관계없이 JSON 으로 직접 쓰고, status 없이 /error 를 직접 부르면 404.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class EnvelopeErrorController implements ErrorController {

	private final ErrorResponseWriter writer;

	@RequestMapping("${spring.web.error.path:/error}")
	public void error(HttpServletRequest request, HttpServletResponse response) throws IOException {
		Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
		CommonErrorCode errorCode = CommonErrorCode.fromStatus(status instanceof Integer code ? code : 404);
		Object uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
		log.warn("[{}] {} {} - error dispatch", errorCode.getCode(), LogSafe.clean(request.getMethod()),
				LogSafe.clean(uri instanceof String s ? s : request.getRequestURI()));
		writer.write(response, errorCode);
	}
}
