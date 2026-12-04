package com.example.ledger.web;

import com.example.ledger.domain.User;
import com.example.ledger.repository.UserRepository;
import com.example.ledger.web.dto.ApiResult;
import com.example.ledger.web.dto.RegisterRequest;
import com.example.ledger.web.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;

    public UserController(UserRepository users, PasswordEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
    }

    @PostMapping
    @SecurityRequirements
    @Operation(summary = "Register a user")
    public ResponseEntity<ApiResult<UserResponse>> register(@Valid @RequestBody RegisterRequest req) {
        if (users.existsByUsername(req.username())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already taken");
        }
        try {
            User saved = users.saveAndFlush(new User(req.username(), encoder.encode(req.password())));
            log.info("{} registered, account {}", saved.getUsername(), saved.getId());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(ApiResult.ok("User registered", new UserResponse(saved.getId(), saved.getUsername())));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already taken");
        }
    }
}
