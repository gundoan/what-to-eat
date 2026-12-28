package com.whattoeat;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * 실제 서버(임의 포트)와 실제 MySQL(Testcontainers)로 도는 통합 테스트.
 * 모든 통합 테스트가 이 설정 하나를 같이 쓰면, 스프링 실행 환경과 MySQL 컨테이너를 한 번만 띄우고 재사용한다.
 * <p>
 * 테스트는 모두 한 곳(127.0.0.1)에서 방을 수백 개 만들고 요청을 몰아 보낸다. 그래서 요청 수 제한은 켠 채로 두되
 * 걸리지 않게 한도를 아주 크게 둔다. 한도에 걸리는지는 RateLimitApiTest가 한도를 낮춘 서버를 따로 띄워 확인한다.
 * </p>
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "app.rate-limit.requests.capacity=1000000", "app.rate-limit.room-creation.capacity=1000000",
				"app.rate-limit.connections-per-ip=1000000" })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public @interface IntegrationTest {
}
