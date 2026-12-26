package dev.revival.security;

import java.time.Clock;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

@Configuration
class SecurityConfig {
    @Bean
    SecurityFilterChain api(HttpSecurity http, Clock clock, @Value("${revival.media-origin}") String mediaOrigin) throws Exception {
        return http
            .authorizeHttpRequests(a -> a
                .requestMatchers("/api/admin/test-drives.csv").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/admin/**").hasAnyRole("ADMIN", Guest.ROLE)
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/guest").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/catalog", "/api/availability", "/api/designs/*", "/api/session", "/actuator/health").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/designs", "/api/test-drives", "/api/my-request", "/api/my-request/*").permitAll()
                .requestMatchers("/error").permitAll()
                .requestMatchers("/api/**", "/actuator/**").denyAll()
                .requestMatchers(HttpMethod.GET, "/**").permitAll() // the site, where this server also serves it
                .anyRequest().denyAll())
            .headers(h -> h
                .contentSecurityPolicy(c -> c.policyDirectives(policy(mediaOrigin)))
                .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
            // Public forms carry no session, so there is nothing for a forged request to abuse.
            .csrf(c -> c.spa().ignoringRequestMatchers("/api/designs", "/api/test-drives", "/api/my-request", "/api/my-request/*"))
            .formLogin(f -> f.loginProcessingUrl("/api/login")
                .successHandler((req, res, who) -> res.setStatus(204))
                .failureHandler((req, res, e) -> res.setStatus(401)))
            .logout(l -> l.logoutUrl("/api/logout").logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
            .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .requestCache(r -> r.disable())
            .addFilterAfter(new ThrottleFilter(clock), HeaderWriterFilter.class)
            .build();
    }

    /** Keep in step with deploy/nginx.conf. */
    private static String policy(String media) {
        return "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob: %1$s; connect-src 'self' data: blob: %1$s; worker-src 'self' blob:; font-src 'self' data:; frame-ancestors 'none'; base-uri 'self'; form-action 'self'".formatted(media).replace(" ;", ";");
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService userDetails(AdminUsers users) {
        return name -> users.findByUsername(name.strip().toLowerCase(Locale.ROOT))
            .map(u -> User.withUsername(u.username()).password(u.passwordHash()).roles("ADMIN").build())
            .orElseThrow(() -> new UsernameNotFoundException("unknown"));
    }
}
