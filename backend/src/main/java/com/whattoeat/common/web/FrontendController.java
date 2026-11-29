package com.whattoeat.common.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 화면 주소로 바로 들어온 요청에 프론트 화면(index.html)을 돌려준다.
 *
 * <p>
 * 화면 사이의 이동은 브라우저 안의 프론트(React Router)가 처리해서, 서버에는 "/rooms/방코드"라는 파일이 없다.
 * 그런데 공유한 링크를 바로 열거나 새로고침하면 브라우저가 이 주소를 서버에 직접 묻는다. 그때 index.html을 주면,
 * 프론트가 주소를 보고 방 화면을 그린다. ("/"는 Spring Boot가 index.html을 알아서 준다.)
 *
 * <p>
 * 모든 주소를 index.html로 돌리지 않고 화면 주소만 적는다. 그래야 잘못된 API 주소는 그대로 404 오류로 보인다.
 * 화면 주소를 새로 만들면(frontend/src/App.tsx) 여기에도 더한다.
 */
@Controller
public class FrontendController {

	/** 방 화면. 방 코드는 영문 대소문자와 숫자다. */
	@GetMapping("/rooms/{code:[A-Za-z0-9]+}")
	public String room() {
		return "forward:/index.html";
	}

}
