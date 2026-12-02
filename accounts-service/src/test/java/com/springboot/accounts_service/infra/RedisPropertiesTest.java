package com.springboot.accounts_service.infra;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Confere como o application.properties resolve o endereco do Redis.
 * Teste unitario: nao sobe Spring, banco nem container.
 * As variaveis de ambiente reais da maquina sao removidas, entao o resultado
 * e o mesmo no IntelliJ, no terminal e no CI.
 */
class RedisPropertiesTest {

    @Test
    @DisplayName("Uses REDIS_HOST and REDIS_PORT when the environment variables are set")
    void shouldUseEnvironmentVariablesWhenSet() throws IOException {
        var environment = environmentWith(Map.of(
                "REDIS_HOST", "redis.internal",
                "REDIS_PORT", "6380"));

        assertThat(environment.getProperty("spring.data.redis.host")).isEqualTo("redis.internal");
        assertThat(environment.getProperty("spring.data.redis.port", Integer.class)).isEqualTo(6380);
    }

    @Test
    @DisplayName("Falls back to the docker compose Redis (localhost:6379) when the variables are missing")
    void shouldFallBackToComposeRedisWhenVariablesAreMissing() throws IOException {
        var environment = environmentWith(Map.of());

        assertThat(environment.getProperty("spring.data.redis.host")).isEqualTo("localhost");
        assertThat(environment.getProperty("spring.data.redis.port", Integer.class)).isEqualTo(6379);
    }

    // Monta um ambiente so com as variaveis informadas e o application.properties,
    // na mesma ordem de prioridade do Spring: variaveis primeiro, arquivo depois.
    private StandardEnvironment environmentWith(Map<String, Object> variables) throws IOException {
        var environment = new StandardEnvironment();
        var sources = environment.getPropertySources();

        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);

        sources.addFirst(new MapPropertySource("variables", variables));
        sources.addLast(new ResourcePropertySource(new ClassPathResource("application.properties")));

        return environment;
    }
}
