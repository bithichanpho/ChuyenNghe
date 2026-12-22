package vn.chuyennghe.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import vn.chuyennghe.security.AccountStatusFilter;
import vn.chuyennghe.security.AuthFailureHandler;
import vn.chuyennghe.security.AuthSuccessHandler;
import vn.chuyennghe.security.LoginRateLimitFilter;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    private final AuthSuccessHandler authSuccessHandler;
    private final AuthFailureHandler authFailureHandler;
    private final LoginRateLimitFilter loginRateLimitFilter;
    private final AccountStatusFilter accountStatusFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/", "/jobs", "/jobs/*", "/companies", "/companies/*", "/handbook", "/handbook/*", "/terms", "/privacy", "/login", "/register", "/verify-email", "/verify-email/pending", "/verify-email/resend", "/forgot-password", "/reset-password", "/assets/**", "/favicon.ico", "/error").permitAll()
                .requestMatchers("/candidate/**").hasRole("CANDIDATE")
                .requestMatchers("/employer/**").hasRole("EMPLOYER")
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .anyRequest().authenticated())
            .formLogin(form -> form.loginPage("/login").loginProcessingUrl("/login").successHandler(authSuccessHandler).failureHandler(authFailureHandler).permitAll())
            .logout(logout -> logout.logoutUrl("/logout").logoutSuccessUrl("/").permitAll())
            .csrf(csrf -> { /* Hệ thống không sử dụng H2 console; CSRF bảo vệ toàn bộ form. */ })
            .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));
        http.addFilterBefore(loginRateLimitFilter, org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class);
        http.addFilterAfter(accountStatusFilter, SecurityContextHolderFilter.class);
        return http.build();
    }
}
