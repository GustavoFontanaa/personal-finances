package com.personalfinance.auth;

import com.personalfinance.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginRateLimiter rateLimiter;
    private final AppProperties properties;

    public AuthController(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            LoginRateLimiter rateLimiter,
            AppProperties properties
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
    }

    public record LoginRequest(
            @NotBlank(message = "Informe o e-mail.") @Email(message = "E-mail inválido.") String email,
            @NotBlank(message = "Informe a senha.") String password
    ) {}

    public record UserInfo(String id, String email, String name) {}

    @PostMapping("/login")
    public UserInfo login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response
    ) {
        String clientKey = resolveClientIp(httpRequest);
        if (rateLimiter.isBlocked(clientKey)) {
            throw ApiException.tooManyRequests("Muitas tentativas de login. Aguarde alguns minutos e tente novamente.");
        }

        AppUser user = userRepository.findByEmailIgnoreCase(request.email().trim())
                .filter(AppUser::isActive)
                .orElse(null);

        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            rateLimiter.recordFailure(clientKey);
            throw ApiException.unauthorized("E-mail ou senha inválidos.");
        }

        rateLimiter.clear(clientKey);
        String token = jwtService.generateToken(user);
        ResponseCookie cookie = buildCookie(token, Duration.ofHours(jwtService.getExpirationHours()));
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

        return new UserInfo(user.getId().toString(), user.getEmail(), user.getDisplayName());
    }

    @PostMapping("/logout")
    public void logout(HttpServletResponse response) {
        ResponseCookie cookie = buildCookie("", Duration.ZERO);
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    @GetMapping("/me")
    public UserInfo me(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof JwtService.TokenClaims claims)) {
            throw ApiException.unauthorized("Não autenticado.");
        }
        return new UserInfo(claims.userId().toString(), claims.email(), claims.name());
    }

    private ResponseCookie buildCookie(String value, Duration maxAge) {
        return ResponseCookie.from(properties.security().cookieName(), value)
                .httpOnly(true)
                .secure(properties.security().cookieSecure())
                .sameSite(properties.security().cookieSameSite())
                .path("/")
                .maxAge(maxAge)
                .build();
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
