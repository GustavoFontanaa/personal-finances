package com.personalfinance.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Arrays;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Admin admin, Security security) {

    public record Admin(String email, String password, String name) {}

    public record Security(
            String jwtSecret,
            long jwtExpirationHours,
            String cookieName,
            boolean cookieSecure,
            String cookieSameSite,
            String allowedOrigins,
            int loginMaxAttempts,
            int loginWindowMinutes
    ) {
        public List<String> allowedOriginList() {
            if (allowedOrigins == null || allowedOrigins.isBlank()) {
                return List.of();
            }
            return Arrays.stream(allowedOrigins.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
        }
    }
}
