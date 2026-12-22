package vn.chuyennghe.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/** Dừng khởi động khi profile production còn mang cấu hình development nguy hiểm. */
@Component
public class ProductionSafetyGuard implements ApplicationRunner {
    private static final Set<String> DANGEROUS_PASSWORDS = Set.of("", "123", "password", "admin", "sa", "changeme");
    private final Environment environment;

    public ProductionSafetyGuard(Environment environment) { this.environment = environment; }

    @Override
    public void run(ApplicationArguments args) {
        String configuredEnvironment = environment.getProperty("app.environment", "development").trim().toLowerCase(Locale.ROOT);
        if (!Set.of("development", "test", "production").contains(configuredEnvironment)) {
            fail("APP_ENVIRONMENT chỉ chấp nhận development, test hoặc production.");
        }
        boolean productionProfile = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));
        if (productionProfile && !"production".equals(configuredEnvironment)) {
            fail("Profile production bắt buộc APP_ENVIRONMENT=production.");
        }
        boolean production = productionProfile || "production".equals(configuredEnvironment);
        if (!production) return;
        requireFalse("chuyennghe.seed.enabled", "Production không được bật dữ liệu demo.");
        requireFalse("chuyennghe.seed.recruitment-test", "Production không được bật scenario test tuyển dụng.");
        String publicUrl = required("app.public-base-url", "Production cần APP_PUBLIC_BASE_URL.");
        if (publicUrl.toLowerCase(Locale.ROOT).contains("localhost") || publicUrl.contains("127.0.0.1"))
            fail("APP_PUBLIC_BASE_URL production không được trỏ tới localhost.");
        String dbUrl = required("spring.datasource.url", "Production cần DB_URL.");
        if (dbUrl.toLowerCase(Locale.ROOT).contains(":h2:")) fail("Production không được dùng cơ sở dữ liệu H2 development.");
        String password = required("spring.datasource.password", "Production cần DB_PASSWORD.");
        if (DANGEROUS_PASSWORDS.contains(password.trim().toLowerCase(Locale.ROOT))) fail("DB_PASSWORD production đang dùng giá trị mặc định nguy hiểm.");
        String ddl = environment.getProperty("spring.jpa.hibernate.ddl-auto", "");
        if (!"validate".equalsIgnoreCase(ddl)) fail("Production bắt buộc JPA_DDL_AUTO=validate.");
        required("spring.mail.username", "Production cần MAIL_USERNAME để gửi email xác minh và đặt lại mật khẩu.");
        required("spring.mail.password", "Production cần MAIL_PASSWORD.");
        String appLog = environment.getProperty("logging.level.vn.chuyennghe", "info");
        String rootLog = environment.getProperty("logging.level.root", "info");
        if ("debug".equalsIgnoreCase(appLog) || "trace".equalsIgnoreCase(appLog)
                || "debug".equalsIgnoreCase(rootLog) || "trace".equalsIgnoreCase(rootLog)) {
            fail("Production không được bật DEBUG/TRACE logging.");
        }
    }

    private String required(String key, String message) {
        String value = environment.getProperty(key);
        if (value == null || value.isBlank()) fail(message);
        return value;
    }

    private void requireFalse(String key, String message) {
        if (environment.getProperty(key, Boolean.class, false)) fail(message);
    }

    private static void fail(String message) { throw new IllegalStateException(message); }
}
