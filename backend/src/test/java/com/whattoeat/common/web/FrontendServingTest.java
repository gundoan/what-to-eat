package com.whattoeat.common.web;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.whattoeat.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 배포하면 Spring Boot가 프론트 파일(index.html, assets/)도 같이 내보낸다. 테스트에서는 src/test/resources/static에 둔 견본 파일을 쓴다.
 * MockMvc는 forward를 따라가지 않으므로, "어디로 넘겼는지"와 "넘겨받은 파일을 어떻게 주는지"를 나눠서 확인한다.
 */
@IntegrationTest
class FrontendServingTest {

	@Autowired
	MockMvc mockMvc;

	@Test
	@DisplayName("공유한 방 링크로 바로 들어오면 프론트 화면(index.html)을 준다")
	void roomLinkServesFrontend() throws Exception {
		mockMvc.perform(get("/rooms/AbCdE12345")).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
	}

	@Test
	@DisplayName("첫 화면(/)도 index.html이다")
	void rootServesFrontend() throws Exception {
		mockMvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
	}

	@Test
	@DisplayName("index.html은 매번 새로 받게 하고, 수정 시각(Last-Modified)을 보내지 않는다")
	void indexIsAlwaysFresh() throws Exception {
		mockMvc.perform(get("/index.html"))
			.andExpect(status().isOk())
			.andExpect(content().string(containsString("<div id=\"root\"></div>")))
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"))
			.andExpect(header().doesNotExist(HttpHeaders.LAST_MODIFIED));
	}

	@Test
	@DisplayName("이름에 해시가 든 assets 파일은 1년 동안 다시 묻지 않고 쓰게 한다")
	void hashedAssetsAreCachedForAYear() throws Exception {
		mockMvc.perform(get("/assets/index-Test1234.js"))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=31536000")))
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("immutable")));
	}

	@Test
	@DisplayName("화면 주소가 아닌 곳은 index.html로 감싸지 않고 404다 (잘못된 API 주소가 숨지 않게)")
	void otherAddressesStayNotFound() throws Exception {
		mockMvc.perform(get("/api/rooms/AbCdE12345/unknown"))
			.andExpect(status().isNotFound())
			.andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE));
		mockMvc.perform(get("/rooms/AbCdE12345/unknown")).andExpect(status().isNotFound());
		mockMvc.perform(get("/rooms/abc.js")).andExpect(status().isNotFound());
	}

}
