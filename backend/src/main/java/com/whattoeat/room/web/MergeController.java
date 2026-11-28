package com.whattoeat.room.web;

import com.whattoeat.common.error.BusinessException;
import com.whattoeat.common.error.ErrorCode;
import com.whattoeat.room.application.MergeService;
import com.whattoeat.room.application.RoomView;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 합치기 단계에서 "나"의 "이 메뉴로 하기"와 "합치기 끝냄"을 다루는 API. 주소의 me는 요청한 본인(쿠키로 확인)을 뜻한다.
 */
@RestController
@RequestMapping("/api/rooms/{code}/me")
public class MergeController {

	private final MergeService mergeService;

	public MergeController(MergeService mergeService) {
		this.mergeService = mergeService;
	}

	/** "이 메뉴로 하기": 내 메뉴를 다른 메뉴에 넣는다. 그 메뉴가 남는다. 상대에게 묻지 않고 바로 되고, 되돌릴 수 없다. */
	@PostMapping("/merge-into")
	public RoomView mergeInto(@PathVariable String code,
			@CookieValue(name = ParticipantCookie.NAME, required = false) String token,
			@RequestBody MergeIntoRequest request) {
		if (request.targetMenuId() == null || request.targetMenuId().isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_REQUEST);
		}
		return mergeService.mergeInto(code, token, request.targetMenuId());
	}

	/** "합치기 끝냄". 한 번 누르면 되돌릴 수 없다. */
	@PostMapping("/merge-done")
	public RoomView finish(@PathVariable String code,
			@CookieValue(name = ParticipantCookie.NAME, required = false) String token) {
		return mergeService.finish(code, token);
	}

	/** @param targetMenuId 내 메뉴를 넣을 메뉴의 공개 번호 */
	public record MergeIntoRequest(String targetMenuId) {
	}

}
