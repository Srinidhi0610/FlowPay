package com.wallet.service;

import com.wallet.security.LoginRateLimiter;
import com.wallet.dto.AuthResponse;
import com.wallet.dto.LoginRequest;
import com.wallet.dto.RegisterRequest;
import com.wallet.dto.UserResponse;
import com.wallet.entity.AuditAction;
import com.wallet.entity.Role;
import com.wallet.entity.User;
import com.wallet.exception.DuplicateEmailException;
import com.wallet.exception.InvalidCredentialsException;
import com.wallet.repository.UserRepository;
import com.wallet.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Map;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;
    private final LoginRateLimiter loginRateLimiter;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService) {
        this(userRepository, passwordEncoder, jwtService, null, new LoginRateLimiter());
    }

    @Autowired
    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       @Autowired(required = false) AuditService auditService,
                       LoginRateLimiter loginRateLimiter) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.loginRateLimiter = loginRateLimiter;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Registration request cannot be null");
        }

        String normalizedEmail = normalizeEmail(request.getEmail());

        if (normalizedEmail.endsWith(WalletService.SYSTEM_EMAIL_DOMAIN)) {
            throw new IllegalArgumentException("This email address is reserved");
        }

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateEmailException("Email is already registered: " + normalizedEmail);
        }

        String encodedPassword = passwordEncoder.encode(request.getPassword());
        User user = new User(request.getName().trim(), normalizedEmail, encodedPassword, Role.CUSTOMER);

        try {
            user = userRepository.save(user);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateEmailException("Email is already registered: " + normalizedEmail);
        }

        if (auditService != null) {
            auditService.record(
                    user.getId(),
                    AuditAction.USER_REGISTERED,
                    "USER",
                    String.valueOf(user.getId()),
                    "SUCCESS",
                    null,
                    Map.of("email", user.getEmail(), "role", user.getRole().name()),
                    "New user registered"
            );
        }
        log.info("User registered userId={} role={}", user.getId(), user.getRole());

        String token = jwtService.generateToken(user);
        long expiresInSeconds = jwtService.getExpirationMs() / 1000;

        return new AuthResponse(token, "Bearer", expiresInSeconds, UserResponse.fromEntity(user));
    }

    // Deliberately not transactional: holding a connection here while the audit row opens a second one
    // lets a burst of logins exhaust the pool.
    public AuthResponse login(LoginRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Login request cannot be null");
        }

        String normalizedEmail = normalizeEmail(request.getEmail());

        loginRateLimiter.assertAllowed(normalizedEmail);

        User user = userRepository.findByEmail(normalizedEmail).orElse(null);

        if (user == null || user.isSystemAccount() || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            loginRateLimiter.recordFailure(normalizedEmail);
            if (auditService != null) {
                auditService.recordInNewTransaction(
                        user != null ? user.getId() : null,
                        AuditAction.LOGIN_FAILURE,
                        "AUTH",
                        normalizedEmail,
                        "FAILURE",
                        null,
                        null,
                        user == null ? "Login failed: unknown email" : "Login failed: invalid password"
                );
            }
            log.warn("Authentication failure for email={}", normalizedEmail);
            throw new InvalidCredentialsException("Invalid email or password");
        }
        loginRateLimiter.recordSuccess(normalizedEmail);

        if (auditService != null) {
            auditService.recordInNewTransaction(
                    user.getId(),
                    AuditAction.LOGIN_SUCCESS,
                    "AUTH",
                    String.valueOf(user.getId()),
                    "SUCCESS",
                    null,
                    Map.of("role", user.getRole().name()),
                    "User logged in successfully"
            );
        }
        log.info("User authenticated userId={} role={}", user.getId(), user.getRole());

        String token = jwtService.generateToken(user);
        long expiresInSeconds = jwtService.getExpirationMs() / 1000;

        return new AuthResponse(token, "Bearer", expiresInSeconds, UserResponse.fromEntity(user));
    }

    /** Revokes every token issued to this user so far. */
    @Transactional
    public void logout(Long userId) {
        userRepository.findById(userId).ifPresent(User::revokeTokens);
    }

    @Transactional(readOnly = true)
    public UserResponse getUserProfile(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID cannot be null");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new InvalidCredentialsException("User not found"));
        return UserResponse.fromEntity(user);
    }

    private String normalizeEmail(String email) {
        if (email == null) {
            return null;
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
