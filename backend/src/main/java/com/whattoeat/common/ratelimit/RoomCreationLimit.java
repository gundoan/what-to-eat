package com.whattoeat.common.ratelimit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 방을 만드는 API에 붙인다. 붙은 API에는 모든 요청에 거는 한도에 더해, 방 만들기 한도를 하나 더 건다({@link RateLimitInterceptor}).
 * <p>
 * 주소("/api/rooms")가 아니라 컨트롤러 메서드에 붙이는 이유: 같은 메서드로 가는 주소는 여러 모양으로 쓸 수 있다
 * (예: "/api/rooms;x=1"). 주소로 고르면 모양만 바꿔 한도를 피할 수 있지만, 메서드로 고르면 피할 수 없다.
 * </p>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RoomCreationLimit {

}
