package com.springboot.accounts_service.infra;

import com.springboot.accounts_service.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RedisConnectionTest {

    private static final String KEY = "test:connection";

    @Autowired
    private StringRedisTemplate redisTemplate;

    @AfterEach
    void cleanUp() {
        redisTemplate.delete(KEY);
    }

    @Test
    @DisplayName("Writes a value to the real Redis started by Testcontainers and reads it back")
    void shouldWriteAndReadValueFromRedis() {
        redisTemplate.opsForValue().set(KEY, "ok");

        assertThat(redisTemplate.opsForValue().get(KEY)).isEqualTo("ok");
    }
}
