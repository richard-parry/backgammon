package com.backgammon.auth.service;

import com.backgammon.auth.dto.AuthModels.AuthResponse;
import com.backgammon.auth.dto.AuthModels.LoginRequest;
import com.backgammon.auth.dto.AuthModels.RegisterRequest;
import com.backgammon.auth.dto.AuthModels.UserProfileResponse;
import com.backgammon.auth.model.UserAccount;
import com.backgammon.auth.repository.UserAccountRepository;
import com.backgammon.auth.security.JwtTokenService;
import com.backgammon.auth.service.AuthExceptions.ForbiddenException;
import com.backgammon.auth.service.AuthExceptions.InvalidCredentialsException;
import com.backgammon.auth.service.AuthExceptions.InvalidTokenException;
import com.backgammon.auth.service.AuthExceptions.UserNotFoundException;
import com.backgammon.auth.service.AuthExceptions.UsernameAlreadyExistsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthService {

    private static final String BEARER_PREFIX = "Bearer ";

    private final UserAccountRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;

    public AuthService(
            UserAccountRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String username = request.username().trim();
        String normalized = normalizeUsername(username);
        if (userRepository.existsByUsernameNormalized(normalized)) {
            throw new UsernameAlreadyExistsException("Username '" + username + "' is already taken.");
        }

        Instant now = Instant.now();
        UserAccount user = new UserAccount(
                UUID.randomUUID().toString(),
                username,
                normalized,
                passwordEncoder.encode(request.password()),
                UserAccount.ROLE_USER,
                now
        );
        user.setLastLoginAt(now);
        UserAccount saved = userRepository.save(user);
        return buildAuthResponse(saved);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String normalized = normalizeUsername(request.username());
        UserAccount user = userRepository.findByUsernameNormalized(normalized)
                .orElseThrow(() -> new InvalidCredentialsException("Invalid username or password."));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidCredentialsException("Invalid username or password.");
        }

        user.setLastLoginAt(Instant.now());
        UserAccount saved = userRepository.save(user);
        return buildAuthResponse(saved);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUser(String authorizationHeader) {
        return validateToken(authorizationHeader)
                .orElseThrow(() -> new InvalidTokenException("Authentication required."));
    }

    @Transactional(readOnly = true)
    public Optional<UserProfileResponse> validateToken(String authorizationHeader) {
        String token = extractBearerToken(authorizationHeader);
        if (token == null) {
            return Optional.empty();
        }
        return jwtTokenService.verifyToken(token)
                .flatMap(claims -> userRepository.findById(claims.userId()))
                .map(AuthService::toProfile);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse lookupUserAsSystem(String authorizationHeader, String username) {
        String token = extractBearerToken(authorizationHeader);
        if (token == null) {
            throw new InvalidTokenException("Authentication required.");
        }
        JwtTokenService.JwtClaims claims = jwtTokenService.verifyToken(token)
                .orElseThrow(() -> new InvalidTokenException("Authentication required."));
        UserAccount caller = userRepository.findById(claims.userId())
                .orElseThrow(() -> new InvalidTokenException("Authentication required."));
        if (!UserAccount.ROLE_SYSTEM.equalsIgnoreCase(claims.role())
                || !UserAccount.ROLE_SYSTEM.equalsIgnoreCase(caller.getRole())) {
            throw new ForbiddenException("System role required.");
        }
        if (username == null || username.isBlank()) {
            throw new UserNotFoundException("User not found.");
        }
        String normalized = normalizeUsername(username);
        UserAccount target = userRepository.findByUsernameNormalized(normalized)
                .orElseThrow(() -> new UserNotFoundException("User '" + username + "' not found."));
        return toProfile(target);
    }

    private AuthResponse buildAuthResponse(UserAccount user) {
        String token = jwtTokenService.generateToken(user);
        return new AuthResponse(
                token,
                "Bearer",
                jwtTokenService.getExpirationSeconds(),
                toProfile(user)
        );
    }

    private static UserProfileResponse toProfile(UserAccount user) {
        return new UserProfileResponse(user.getId(), user.getUsername(), user.getRole(), user.getCreatedAt());
    }

    private static String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private static String extractBearerToken(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }
}
