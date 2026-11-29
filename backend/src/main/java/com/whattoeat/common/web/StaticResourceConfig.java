package com.whattoeat.common.web;

import java.time.Duration;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 프론트 파일을 브라우저가 얼마나 오래 저장해 두고 쓸지 정한다.
 *
 * <ul>
 * <li>assets/의 파일: 이름에 내용의 해시가 들어 있다(예: index-DAtPZGAl.js). 내용이 바뀌면 이름도 바뀌므로, 1년 동안 서버에 다시 묻지 않고
 * 저장해 둔 것을 쓴다.</li>
 * <li>그 밖의 파일(index.html 등): 이름이 늘 같아서, 매번 서버에서 새로 받는다(application.yml의 spring.web.resources.cache).
 * 새로 배포한 뒤에 브라우저가 예전 index.html을 쓰면, 이미 없어진 예전 assets 파일을 찾느라 빈 화면이 나오기 때문이다.</li>
 * </ul>
 */
@Configuration
class StaticResourceConfig implements WebMvcConfigurer {

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		registry.addResourceHandler("/assets/**")
			.addResourceLocations("classpath:/static/assets/")
			.setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
	}

}
