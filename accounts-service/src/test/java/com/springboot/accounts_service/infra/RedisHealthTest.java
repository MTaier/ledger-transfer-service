package com.springboot.accounts_service.infra;

import com.springboot.accounts_service.TestcontainersConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.boot.health.registry.ReactiveHealthContributorRegistry;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

// O Redis e so um atalho da idempotencia: se ele cair, a aplicacao continua correta.
// Por isso ele nao pode entrar no status geral do /actuator/health,
// senao um orquestrador tiraria a aplicacao do ar por causa dele.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RedisHealthTest {

    @Autowired
    private HealthContributorRegistry healthContributorRegistry;

    @Autowired
    private ObjectProvider<ReactiveHealthContributorRegistry> reactiveHealthContributorRegistry;

    @Test
    @DisplayName("Redis is not part of the overall /actuator/health status, while the database still is")
    void redisShouldNotAffectOverallHealth() {
        assertThat(healthContributorRegistry.getContributor("db")).as("database health").isNotNull();
        assertThat(healthContributorRegistry.getContributor("redis")).as("redis health").isNull();

        var reactive = reactiveHealthContributorRegistry.getIfAvailable();
        if (reactive != null) {
            assertThat(reactive.getContributor("redis")).as("reactive redis health").isNull();
        }
    }
}
