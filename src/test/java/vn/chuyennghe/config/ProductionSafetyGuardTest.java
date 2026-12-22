package vn.chuyennghe.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class ProductionSafetyGuardTest {
    @Test
    void developmentConfigurationIsNotBlocked() {
        assertDoesNotThrow(() -> new ProductionSafetyGuard(new MockEnvironment())
                .run(new DefaultApplicationArguments()));
    }

    @Test
    void productionRejectsDangerousDefaults() {
        MockEnvironment env = new MockEnvironment().withProperty("spring.profiles.active", "production");
        env.setActiveProfiles("production");
        env.setProperty("app.environment", "production");
        env.setProperty("chuyennghe.seed.enabled", "true");
        assertThrows(IllegalStateException.class,
                () -> new ProductionSafetyGuard(env).run(new DefaultApplicationArguments()));
    }

    @Test
    void rejectsUnknownEnvironmentAndProductionProfileWithoutExplicitEnvironment() {
        MockEnvironment unknown = new MockEnvironment().withProperty("app.environment", "staging");
        assertThrows(IllegalStateException.class,
                () -> new ProductionSafetyGuard(unknown).run(new DefaultApplicationArguments()));

        MockEnvironment missing = new MockEnvironment();
        missing.setActiveProfiles("production");
        assertThrows(IllegalStateException.class,
                () -> new ProductionSafetyGuard(missing).run(new DefaultApplicationArguments()));
    }

    @Test
    void validProductionConfigurationPasses() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("production");
        env.setProperty("app.environment", "production");
        env.setProperty("chuyennghe.seed.enabled", "false");
        env.setProperty("app.public-base-url", "https://chuyennghe.example");
        env.setProperty("spring.datasource.url", "jdbc:mysql://db/chuyennghe");
        env.setProperty("spring.datasource.password", "long-random-secret");
        env.setProperty("spring.jpa.hibernate.ddl-auto", "validate");
        env.setProperty("spring.mail.username", "mailer@example.com");
        env.setProperty("spring.mail.password", "mail-secret");
        assertDoesNotThrow(() -> new ProductionSafetyGuard(env).run(new DefaultApplicationArguments()));
    }

    @Test
    void supabaseProfileDisablesDemoSeedByDefaultButAllowsExplicitOverride() throws IOException {
        String config = new ClassPathResource("application-supabase.yml")
                .getContentAsString(StandardCharsets.UTF_8);

        assertTrue(config.contains("enabled: ${CHUYENNGHE_SEED:${APP_SEED_DEMO_DATA:false}}"));
        assertTrue(config.contains("recruitment-test: ${CHUYENNGHE_SEED_RECRUITMENT_TEST:false}"));
    }
}
