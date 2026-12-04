package com.example.ledger.repository;

import com.example.ledger.domain.Transaction;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    @Query("""
            select t from Transaction t
            where t.user.id = :userId
              and t.createdAt >= :from
              and t.createdAt < :to
            """)
    Page<Transaction> findForUser(@Param("userId") UUID userId,
                                  @Param("from") Instant from,
                                  @Param("to") Instant to,
                                  Pageable pageable);

    Optional<Transaction> findByIdAndUserId(UUID id, UUID userId);

    long deleteByIdAndUserId(UUID id, UUID userId);

    List<Transaction> findByUserIdAndReversalOfIn(UUID userId, Collection<UUID> originalIds);

    boolean existsByReversalOf(UUID originalId);

    Optional<Transaction> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
}
