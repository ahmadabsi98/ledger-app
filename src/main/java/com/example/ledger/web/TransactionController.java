package com.example.ledger.web;

import com.example.ledger.domain.Transaction;
import com.example.ledger.service.TransactionService;
import com.example.ledger.web.dto.ApiResult;
import com.example.ledger.web.dto.CreateTransactionRequest;
import com.example.ledger.web.dto.PageResponse;
import com.example.ledger.web.dto.TransactionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transactions")
@Validated
@Tag(name = "Transactions", description = "Operations are always scoped to the authenticated user")
public class TransactionController {

    private static final String NOT_FOUND = "Transaction not found";

    private final TransactionService service;

    public TransactionController(TransactionService service) {
        this.service = service;
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    private static <T> ResponseEntity<ApiResult<T>> notFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResult.error(NOT_FOUND));
    }

    @PostMapping
    @Operation(summary = "Record a transaction")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(responseCode = "200", description = "Idempotent replay of an earlier request")
    @ApiResponse(responseCode = "400", description = "Validation error")
    @ApiResponse(responseCode = "409", description = "Idempotency-Key reused with a different body")
    public ResponseEntity<ApiResult<TransactionResponse>> create(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Optional unique client-generated key, 8-64 chars")
            @RequestHeader(value = "Idempotency-Key", required = false)
            @Pattern(regexp = "^[A-Za-z0-9._-]{8,64}$", message = "must be 8-64 chars of letters, digits, '.', '_' or '-'")
            String idempotencyKey,
            @Valid @RequestBody CreateTransactionRequest request) {
        var result = service.create(userId(jwt), request, idempotencyKey);
        var tx = result.transaction();
        var body = TransactionResponse.from(tx, service.reversalsOf(userId(jwt), List.of(tx.getId())).get(tx.getId()));
        if (!result.created()) {
            return ResponseEntity.ok(ApiResult.ok("Transaction already recorded with this Idempotency-Key", body));
        }
        return ResponseEntity.created(URI.create("/api/v1/transactions/" + body.id()))
                .body(ApiResult.ok("Transaction created", body));
    }

    @GetMapping
    @Operation(summary = "List my transactions (paginated, newest first)")
    public ApiResult<PageResponse<TransactionResponse>> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID userId = userId(jwt);
        Page<Transaction> result = service.list(userId, from, to, page, size);
        Map<UUID, UUID> reversals = service.reversalsOf(userId, result.map(Transaction::getId).getContent());
        var pageBody = PageResponse.from(result.map(t -> TransactionResponse.from(t, reversals.get(t.getId()))));
        return ApiResult.ok("Transactions retrieved", pageBody);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one of my transactions")
    @ApiResponse(responseCode = "404", description = "Not found")
    public ResponseEntity<ApiResult<TransactionResponse>> get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        UUID userId = userId(jwt);
        return service.get(userId, id)
                .map(t -> ResponseEntity.ok(ApiResult.ok("Transaction found",
                        TransactionResponse.from(t, service.reversalsOf(userId, List.of(id)).get(id)))))
                .orElseGet(TransactionController::notFound);
    }

    @PostMapping("/{id}/reversal")
    @Operation(summary = "Reverse one of my transactions")
    @ApiResponse(responseCode = "201", description = "Reversal created")
    @ApiResponse(responseCode = "404", description = "Not found")
    @ApiResponse(responseCode = "409", description = "Already reversed, or the transaction is itself a reversal")
    public ResponseEntity<ApiResult<TransactionResponse>> reverse(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.reverse(userId(jwt), id)
                .map(r -> ResponseEntity.created(URI.create("/api/v1/transactions/" + r.getId()))
                        .body(ApiResult.ok("Transaction reversed", TransactionResponse.from(r, null))))
                .orElseGet(TransactionController::notFound);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete one of my transactions")
    @ApiResponse(responseCode = "200", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "Not found")
    @ApiResponse(responseCode = "409", description = "Transaction has a reversal; delete the reversal first")
    public ResponseEntity<ApiResult<Void>> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.delete(userId(jwt), id)
                ? ResponseEntity.ok(ApiResult.ok("Transaction deleted"))
                : notFound();
    }
}
