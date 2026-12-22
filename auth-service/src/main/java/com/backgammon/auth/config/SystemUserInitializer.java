package com.backgammon.auth.config;

import com.backgammon.auth.model.UserAccount;
import com.backgammon.auth.repository.UserAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Component
public class SystemUserInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SystemUserInitializer.class);
    private static final String DEFAULT_DEV_PASSWORD = "backgammon-local-dev-system-password";

    private final UserAccountRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final boolean enabled;
    private final String username;
    private final String password;

    public SystemUserInitializer(
            UserAccountRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${backgammon.auth.system-user.enabled:true}") boolean enabled,
            @Value("${backgammon.auth.system-user.username:system-importer}") String username,
            @Value("${backgammon.auth.system-user.password:backgammon-local-dev-system-password}") String password
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.enabled = enabled;
        this.username = username;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("System user initialization is disabled.");
            return;
        }
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            log.warn("System user initialization skipped because username or password is blank.");
            return;
        }

        String trimmedUsername = username.trim();
        if (DEFAULT_DEV_PASSWORD.equals(password)) {
            log.warn("System user '{}' is using the default local development password. Set AUTH_SYSTEM_USER_PASSWORD in production.", trimmedUsername);
        }

        String normalized = trimmedUsername.toLowerCase(Locale.ROOT);
        Optional<UserAccount> existingOpt = userRepository.findByUsernameNormalized(normalized);
        if (existingOpt.isEmpty()) {
            UserAccount systemUser = new UserAccount(
                    UUID.randomUUID().toString(),
                    trimmedUsername,
                    normalized,
                    passwordEncoder.encode(password),
                    UserAccount.ROLE_SYSTEM,
                    Instant.now()
            );
            userRepository.save(systemUser);
            log.info("Created system user '{}' with role {}.", trimmedUsername, UserAccount.ROLE_SYSTEM);
            return;
        }

        UserAccount existing = existingOpt.get();
        boolean changed = false;
        if (!UserAccount.ROLE_SYSTEM.equalsIgnoreCase(existing.getRole())) {
            existing.setRole(UserAccount.ROLE_SYSTEM);
            changed = true;
        }
        if (!passwordEncoder.matches(password, existing.getPasswordHash())) {
            existing.setPasswordHash(passwordEncoder.encode(password));
            changed = true;
        }
        if (changed) {
            userRepository.save(existing);
            log.info("Updated system user '{}' role/credentials.", trimmedUsername);
        } else {
            log.debug("System user '{}' is already initialized with role {}.", trimmedUsername, UserAccount.ROLE_SYSTEM);
        }
    }
}
