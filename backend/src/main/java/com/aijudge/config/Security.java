package com.aijudge.config;

import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

@Configuration
@EnableMethodSecurity
public class Security {
    @Bean BCryptPasswordEncoder encoder() { return new BCryptPasswordEncoder(); }
    @Bean HttpSessionSecurityContextRepository sessions() { return new HttpSessionSecurityContextRepository(); }
    @Bean HttpSessionCsrfTokenRepository tokens() { return new HttpSessionCsrfTokenRepository(); }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, HttpSessionSecurityContextRepository sessions,
                                    HttpSessionCsrfTokenRepository tokens) throws Exception {
        return http.securityContext(s -> s.securityContextRepository(sessions))
                .csrf(c -> c.csrfTokenRepository(tokens))
                .requestCache(c -> c.disable())
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.GET, "/api/v1/health/ready").permitAll()
                        .requestMatchers("/api/v1/auth/csrf", "/api/v1/auth/login", "/api/v1/auth/register",
                                "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**", "/v3/api-docs.yaml", "/error").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint((q,r,x) -> r.setStatus(401))
                        .accessDeniedHandler((q,r,x) -> r.setStatus(403)))
                .logout(l -> l.disable())
                .build();
    }
}
