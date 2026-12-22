package vn.chuyennghe.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class TimeConfig {
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Bean
    Clock businessClock(@Value("${app.time-zone:Asia/Ho_Chi_Minh}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }

    /** Đồng bộ @Future/@FutureOrPresent với cùng múi giờ nghiệp vụ của các service. */
    @Bean
    LocalValidatorFactoryBean defaultValidator(Clock businessClock) {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.setConfigurationInitializer(configuration ->
                configuration.clockProvider(() -> businessClock));
        return validator;
    }
}
