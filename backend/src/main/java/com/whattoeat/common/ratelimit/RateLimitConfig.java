package com.whattoeat.common.ratelimit;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** 요청 수 제한 설정(app.rate-limit)을 읽는다. */
@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
class RateLimitConfig {

}
