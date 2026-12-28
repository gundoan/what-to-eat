package com.whattoeat.common.ratelimit;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * API 요청을 컨트롤러에 닿기 전에 센다. 한도를 넘으면 RateLimiter가 던진 예외가 GlobalExceptionHandler로 가서 429 응답이 된다.
 * <p>
 * IP는 request.getRemoteAddr()로 읽는다. 배포에서는 모든 요청이 앞단의 Caddy를 거쳐 와서 원래는 Caddy의 IP가 나오지만,
 * Caddy가 X-Forwarded-For 헤더에 적어 준 손님 IP로 Tomcat이 바꿔 준다(application.yml의 server.request.header.forwarded).
 * </p>
 */
@Component
class RateLimitInterceptor implements HandlerInterceptor {

	private final RateLimiter rateLimiter;

	RateLimitInterceptor(RateLimiter rateLimiter) {
		this.rateLimiter = rateLimiter;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		// 방 화면(SSE) 연결이 끝날 때처럼, 이미 센 요청이 서버 안에서 한 번 더 지나가는 경우(비동기 디스패치)는 세지 않는다.
		if (request.getDispatcherType() != DispatcherType.REQUEST) {
			return true;
		}
		String ip = request.getRemoteAddr();
		rateLimiter.checkRequest(ip);
		if (handler instanceof HandlerMethod method && method.hasMethodAnnotation(RoomCreationLimit.class)) {
			rateLimiter.checkRoomCreation(ip);
		}
		return true;
	}

}
