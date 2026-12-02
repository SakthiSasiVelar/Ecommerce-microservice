package com.learn.product.config;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {

    private static final String DEFAULT_AUDITOR = "system";

    // Auditing: fills createdBy from the header the gateway will forward later
    @Bean
    AuditorAware<String> auditorProvider() {
        return () -> Optional.of(currentUserId());
    }

    private String currentUserId() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            String userId = request.getHeader(RequestHeaders.USER_ID);
            if (userId != null && !userId.isBlank()) {
                return userId;
            }
        }
        return DEFAULT_AUDITOR;
    }
}
