package com.example.ledger.service;

import static com.example.ledger.config.LogSanitizer.maskIban;

import com.example.ledger.domain.Transaction;
import com.example.ledger.domain.User;
import com.example.ledger.exception.IdempotencyConflictException;
import com.example.ledger.exception.TransactionConflictException;
import com.example.ledger.repository.TransactionRepository;
import com.example.ledger.repository.UserRepository;
import com.example.ledger.web.dto.CreateTransactionRequest;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransactionService {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);

    public static final int MAX_PAGE_SIZE = 100;
    private static final Instant MIN = Instant.EPOCH;
    private static final Instant MAX = Instant.parse("9999-01-01T00:00:00Z");
    private static final Sort ORDER = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    public record CreateResult(Transaction transaction, boolean created) {
    }

    private final TransactionRepository transactions;
    private final UserRepository users;
    private final ValidationService validation;

    public TransactionService(TransactionRepository transactions, UserRepository users,
                              ValidationService validation) {
        this.transactions = transactions;
        this.users = users;
        this.validation = validation;
    }

    public CreateResult create(UUID userId, CreateTransactionRequest req, String idempotencyKey) {
        validation.validate(req);

        if (idempotencyKey != null) {
            var existing = transactions.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
            if (existing.isPresent()) {
                return replay(existing.get(), req);
            }
        }
        User owner = users.getReferenceById(userId);
        Transaction tx = new Transaction(owner, req.amount(), req.currency(), req.description(),
                req.counterpartyIban(), idempotencyKey);
        try {
            Transaction saved = transactions.saveAndFlush(tx);
            log.info("New {} transaction {} for user {}, counterparty {}",
                    saved.getCurrency(), saved.getId(), userId, maskIban(saved.getCounterpartyIban()));
            return new CreateResult(saved, true);
        } catch (DataIntegrityViolationException e) {
            var winner = idempotencyKey == null
                    ? Optional.<Transaction>empty()
                    : transactions.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
            if (winner.isEmpty()) {
                log.error("Could not save a transaction for user {}", userId, e);
                throw e;
            }
            log.info("Two requests with the same idempotency key arrived together for user {}; kept {}",
                    userId, winner.get().getId());
            return replay(winner.get(), req);
        }
    }

    private CreateResult replay(Transaction existing, CreateTransactionRequest req) {
        boolean same = existing.getAmount().compareTo(req.amount()) == 0
                && existing.getCurrency().equals(req.currency())
                && existing.getDescription().equals(req.description())
                && existing.getCounterpartyIban().equals(req.counterpartyIban());
        if (!same) {
            log.warn("Idempotency key of transaction {} was reused with different details", existing.getId());
            throw new IdempotencyConflictException();
        }
        log.debug("Retry matched transaction {}, nothing new saved", existing.getId());
        return new CreateResult(existing, false);
    }

    public Page<Transaction> list(UUID userId, Instant from, Instant to, int page, int size) {
        Instant f = from == null ? MIN : from;
        Instant t = to == null ? MAX : to;
        if (!f.isBefore(t)) {
            throw new IllegalArgumentException("'from' must be before 'to'");
        }
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("page must be >= 0 and size between 1 and " + MAX_PAGE_SIZE);
        }
        return transactions.findForUser(userId, f, t, PageRequest.of(page, size, ORDER));
    }

    public Optional<Transaction> reverse(UUID userId, UUID id) {
        Optional<Transaction> found = transactions.findByIdAndUserId(id, userId);
        if (found.isEmpty()) {
            logNotFound(userId, id);
            return Optional.empty();
        }
        Transaction original = found.get();
        if (original.getReversalOf() != null) {
            throw new TransactionConflictException("A reversal cannot itself be reversed");
        }
        if (transactions.existsByReversalOf(id)) {
            throw new TransactionConflictException("Transaction has already been reversed");
        }
        try {
            Transaction saved = transactions.saveAndFlush(Transaction.reversalOf(original, users.getReferenceById(userId)));
            log.info("User {} reversed transaction {} (reversal {})", userId, id, saved.getId());
            return Optional.of(saved);
        } catch (DataIntegrityViolationException e) {
            throw new TransactionConflictException("Transaction has already been reversed");
        }
    }

    public Map<UUID, UUID> reversalsOf(UUID userId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return transactions.findByUserIdAndReversalOfIn(userId, ids).stream()
                .collect(Collectors.toMap(Transaction::getReversalOf, Transaction::getId));
    }

    @Transactional
    public boolean delete(UUID userId, UUID id) {
        if (transactions.findByIdAndUserId(id, userId).isPresent() && transactions.existsByReversalOf(id)) {
            throw new TransactionConflictException("Transaction has a reversal. Delete the reversal first");
        }
        boolean deleted = transactions.deleteByIdAndUserId(id, userId) > 0;
        if (deleted) {
            log.info("User {} deleted transaction {}", userId, id);
        } else {
            logNotFound(userId, id);
        }
        return deleted;
    }

    public Optional<Transaction> get(UUID userId, UUID id) {
        Optional<Transaction> result = transactions.findByIdAndUserId(id, userId);
        if (result.isEmpty()) {
            logNotFound(userId, id);
        }
        return result;
    }

    private static void logNotFound(UUID userId, UUID id) {
        log.info("User {} asked for transaction {}, which isn't theirs or doesn't exist", userId, id);
    }
}
