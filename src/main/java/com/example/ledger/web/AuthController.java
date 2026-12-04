package com.example.ledger.web;

import com.example.ledger.config.SecurityConfig.LedgerUser;
import com.example.ledger.config.TokenService;
import com.example.ledger.web.dto.ApiResult;
import com.example.ledger.web.dto.LoginRequest;
import com.example.ledger.web.dto.TokenResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AuthenticationManager authenticationManager;
    private final TokenService tokens;

    public AuthController(AuthenticationManager authenticationManager, TokenService tokens) {
        this.authenticationManager = authenticationManager;
        this.tokens = tokens;
    }

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Log in and get an access token")
    @ApiResponse(responseCode = "200", description = "Logged in")
    @ApiResponse(responseCode = "401", description = "Wrong username or password")
    public ResponseEntity<ApiResult<TokenResponse>> login(@Valid @RequestBody LoginRequest req) {
        Authentication auth;
        try {
            auth = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(req.username(), req.password()));
        } catch (AuthenticationException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResult.error("Invalid username or password"));
        }
        LedgerUser user = (LedgerUser) auth.getPrincipal();
        var token = tokens.issue(user.id(), user.username());
        log.info("{} signed in", user.username());
        long expiresIn = Duration.between(Instant.now(), token.expiresAt()).toSeconds();
        return ResponseEntity.ok(ApiResult.ok("Login successful", new TokenResponse(token.value(), "Bearer", expiresIn)));
    }
}
