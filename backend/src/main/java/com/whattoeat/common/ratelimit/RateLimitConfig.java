package com.whattoeat.common.ratelimit;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 요청 수 제한 설정(app.rate-limit)을 읽고, API 요청마다 요청 수를 세게 한다. */
@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
class RateLimitConfig implements WebMvcConfigurer {

	private final RateLimitInterceptor rateLimitInterceptor;

	RateLimitConfig(RateLimitInterceptor rateLimitInterceptor) {
		this.rateLimitInterceptor = rateLimitInterceptor;
	}

	/**
	 * 화면 파일(HTML, JS, CSS, 글꼴)은 세지 않는다. 가벼워서 서버에 부담이 적고, 페이지를 한 번 열 때 여러 개를 받아서
	 * 같이 세면 API 한도를 그만큼 크게 잡아야 한다.
	 */
	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(rateLimitInterceptor).addPathPatterns("/api/**");
	}

}
