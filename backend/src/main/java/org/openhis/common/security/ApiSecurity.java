// Codex 辅助搭建，轮次与归属由 TriageSessions 校验。未列出的路径或方法默认拒绝。
package org.openhis.common.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class ApiSecurity {
    @Bean
    SecurityFilterChain apiSecurityChain(HttpSecurity http) throws Exception {
        return http
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.ignoringRequestMatchers("/api/v1/triage/**"))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.GET, "/api/v1/departments", "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/triage/sessions", "/api/v1/triage/messages",
                                "/api/v1/triage/departments/select", "/api/v1/triage/slots/select",
                                "/api/v1/triage/confirm").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/triage/state").permitAll()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/triage/sessions/current").permitAll()
                        .anyRequest().denyAll())
                .build();
    }
}
