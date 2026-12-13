package com.korpay.merchant.support.security;

import com.korpay.merchant.support.api.ErrorResponseWriter;
import com.korpay.merchant.support.exception.CommonErrorCode;
import com.korpay.merchant.support.exception.LogSafe;
import com.korpay.merchant.support.exception.PayloadTooLargeException;
import com.korpay.merchant.support.logging.RequestLogContextFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청 본문 크기 상한 64KB(Tomcat maxPostSize 는 폼에만 적용되어 JSON 은 직접 막는다) → 413 PAYLOAD_TOO_LARGE.
 * Content-Length 초과는 읽기 전에, chunked 는 읽는 도중 상한을 넘는 순간 막는다. 메서드 필터(HttpMethodFilter) 다음, Logbook 을 포함한 나머지 필터보다 먼저 실행한다.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 4)
@RequiredArgsConstructor
public class RequestBodyLimitFilter extends OncePerRequestFilter {

	static final long MAX_BODY_BYTES = 64 * 1024;

	private final ErrorResponseWriter writer;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		long contentLength = request.getContentLengthLong();
		if (contentLength > MAX_BODY_BYTES) {
			log.warn("[{}] {} - Content-Length {}", CommonErrorCode.PAYLOAD_TOO_LARGE.getCode(), LogSafe.target(request), contentLength);
			writer.write(response, CommonErrorCode.PAYLOAD_TOO_LARGE);
			return;
		}
		if (contentLength >= 0) {
			chain.doFilter(request, response);
			return;
		}
		// chunked: MVC 앞의 필터(Logbook)가 먼저 읽다 넘으면 GlobalExceptionHandler 를 거치지 않으므로 여기서 413 으로 바꾼다
		try {
			chain.doFilter(new LimitedBodyRequest(request), response);
		} catch (PayloadTooLargeException _) {
			log.warn("[{}] {} - chunked body over limit", CommonErrorCode.PAYLOAD_TOO_LARGE.getCode(), LogSafe.target(request));
			if (!response.isCommitted()) {
				String requestId = response.getHeader(RequestLogContextFilter.REQUEST_ID_HEADER);
				response.reset(); // 헤더까지 지워지므로 요청 ID 는 다시 붙인다
				if (requestId != null) {
					response.setHeader(RequestLogContextFilter.REQUEST_ID_HEADER, requestId);
				}
				writer.write(response, CommonErrorCode.PAYLOAD_TOO_LARGE);
			}
		}
	}

	/** 길이를 모르는 본문을 읽는 동안 상한을 넘으면 중단시키는 요청 래퍼 */
	private static final class LimitedBodyRequest extends HttpServletRequestWrapper {

		private LimitedBodyRequest(HttpServletRequest request) {
			super(request);
		}

		@Override
		public ServletInputStream getInputStream() throws IOException {
			return new LimitedInputStream(super.getInputStream());
		}
	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	private static final class LimitedInputStream extends ServletInputStream {

		private final ServletInputStream delegate;
		private long read;

		@Override
		public int read() throws IOException {
			int b = delegate.read();
			if (b >= 0) {
				count(1);
			}
			return b;
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			int n = delegate.read(buffer, offset, length);
			if (n > 0) {
				count(n);
			}
			return n;
		}

		private void count(int n) throws PayloadTooLargeException {
			read += n;
			if (read > MAX_BODY_BYTES) {
				throw new PayloadTooLargeException(MAX_BODY_BYTES);
			}
		}

		@Override
		public boolean isFinished() {
			return delegate.isFinished();
		}

		@Override
		public boolean isReady() {
			return delegate.isReady();
		}

		@Override
		public void setReadListener(ReadListener listener) {
			delegate.setReadListener(listener);
		}
	}
}
