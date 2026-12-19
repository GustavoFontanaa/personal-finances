package com.personalfinance.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Single-user bootstrapper. There is intentionally NO signup endpoint.
 * The single user is provisioned directly from environment variables or directly in PostgreSQL.
 */
@Component
public class BootstrapAdminRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminRunner.class);

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties properties;

    public BootstrapAdminRunner(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AppProperties properties
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String email = properties.admin().email();
        String password = properties.admin().password();
        String name = properties.admin().name();

        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            if (userRepository.count() == 0) {
                log.warn("No user found in app_users and APP_ADMIN_EMAIL / APP_ADMIN_PASSWORD not set.");
            }
            return;
        }

        String normalizedEmail = email.trim().toLowerCase();
        Instant now = Instant.now();

        userRepository.findByEmailIgnoreCase(normalizedEmail).ifPresentOrElse(
                existing -> log.info("Single-user account already present: {}", normalizedEmail),
                () -> {
                    String hash = passwordEncoder.encode(password);
                    AppUser user = new AppUser(
                            UUID.randomUUID(),
                            normalizedEmail,
                            (name == null || name.isBlank()) ? "Meu Controle" : name.trim(),
                            hash,
                            now
                    );
                    userRepository.save(user);
                    log.info("Single-user account created from environment variables: {}", normalizedEmail);
                }
        );
    }
}
