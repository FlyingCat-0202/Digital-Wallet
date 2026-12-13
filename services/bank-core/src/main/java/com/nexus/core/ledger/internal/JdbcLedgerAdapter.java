package com.nexus.core.ledger.internal;

import com.nexus.core.common.CoreException;
import com.nexus.core.common.ErrorCode;
import com.nexus.core.common.LockOrdering;
import com.nexus.core.ledger.api.LedgerPort;
import com.nexus.core.ledger.api.ProvisionResult;
import com.nexus.core.ledger.domain.Account;
import com.nexus.core.ledger.domain.AccountStatus;
import com.nexus.core.ledger.domain.AccountType;
import com.nexus.core.ledger.domain.Hold;
import com.nexus.core.ledger.domain.HoldReferenceType;
import com.nexus.core.ledger.domain.HoldStatus;
import com.nexus.core.ledger.domain.JournalCommand;
import com.nexus.core.ledger.domain.PostingLeg;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class JdbcLedgerAdapter implements LedgerPort {

    private static final RowMapper<Account> ACCOUNT_MAPPER = (rs, rowNum) -> {
        Number shardNum = (Number) rs.getObject("shard_index");
        return new Account(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("account_number"),
                rs.getString("holder_name"),
                AccountType.valueOf(rs.getString("account_type")),
                shardNum != null ? shardNum.intValue() : null,
                rs.getString("currency"),
                rs.getLong("ledger_balance"),
                rs.getLong("held_balance"),
                AccountStatus.valueOf(rs.getString("status")),
                toInstant(rs.getTimestamp("created_at")),
                toInstant(rs.getTimestamp("updated_at"))
        );
    };

    private static final RowMapper<Hold> HOLD_MAPPER = (rs, rowNum) -> new Hold(
            rs.getObject("id", UUID.class),
            rs.getObject("account_id", UUID.class),
            HoldReferenceType.valueOf(rs.getString("reference_type")),
            rs.getObject("reference_id", UUID.class),
            rs.getLong("amount_vnd"),
            HoldStatus.valueOf(rs.getString("status")),
            toInstant(rs.getTimestamp("expires_at")),
            toInstant(rs.getTimestamp("created_at")),
            toInstant(rs.getTimestamp("resolved_at"))
    );

    private final JdbcClient jdbcClient;
    private final TransactionTemplate transactionTemplate;

    public JdbcLedgerAdapter(JdbcClient jdbcClient, TransactionTemplate transactionTemplate) {
        this.jdbcClient = jdbcClient;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public ProvisionResult provisionCasaAccount(UUID userId, String holderName) {
        return transactionTemplate.execute(status -> {
            UUID newId = UUID.randomUUID();
            String accountNumber = generateCasaNumber(userId);
            int inserted = jdbcClient.sql("""
                            INSERT INTO ledger.accounts (
                                id, user_id, account_number, holder_name, account_type, currency, status
                            )
                            VALUES (:id, :userId, :accountNumber, :holderName, 'CASA', 'VND', 'ACTIVE')
                            ON CONFLICT (user_id) WHERE account_type = 'CASA' DO NOTHING
                            """)
                    .param("id", newId)
                    .param("userId", userId)
                    .param("accountNumber", accountNumber)
                    .param("holderName", holderName)
                    .update();

            Account account = findCasaByUserId(userId)
                    .orElseThrow(() -> CoreException.internal(
                            ErrorCode.ACCOUNT_NOT_FOUND,
                            "Failed to load provisioned CASA account for user: " + userId
                    ));
            return new ProvisionResult(account, inserted == 0);
        });
    }

    @Override
    public Optional<Account> findCasaByUserId(UUID userId) {
        return jdbcClient.sql("""
                        SELECT id, user_id, account_number, holder_name, account_type, shard_index,
                               currency, ledger_balance, held_balance, status, created_at, updated_at
                        FROM ledger.accounts
                        WHERE user_id = :userId AND account_type = 'CASA'
                        """)
                .param("userId", userId)
                .query(ACCOUNT_MAPPER)
                .optional();
    }

    @Override
    public Optional<Account> findByAccountNumber(String accountNumber) {
        return jdbcClient.sql("""
                        SELECT id, user_id, account_number, holder_name, account_type, shard_index,
                               currency, ledger_balance, held_balance, status, created_at, updated_at
                        FROM ledger.accounts
                        WHERE account_number = :accountNumber
                        """)
                .param("accountNumber", accountNumber)
                .query(ACCOUNT_MAPPER)
                .optional();
    }

    @Override
    public Account findSystemTreasury() {
        return jdbcClient.sql("""
                        SELECT id, user_id, account_number, holder_name, account_type, shard_index,
                               currency, ledger_balance, held_balance, status, created_at, updated_at
                        FROM ledger.accounts
                        WHERE account_type = 'SYSTEM_TREASURY'
                        """)
                .query(ACCOUNT_MAPPER)
                .optional()
                .orElseThrow(() -> CoreException.notFound(
                        ErrorCode.ACCOUNT_NOT_FOUND,
                        "SYSTEM_TREASURY account not seeded"
                ));
    }

    @Override
    public Account findSystemShardAccount(AccountType systemType, int shardIndex) {
        if (systemType == AccountType.CASA || systemType == AccountType.SYSTEM_TREASURY) {
            throw CoreException.internal(
                    ErrorCode.VALIDATION_ERROR,
                    "Account type is not sharded: " + systemType
            );
        }
        return jdbcClient.sql("""
                        SELECT id, user_id, account_number, holder_name, account_type, shard_index,
                               currency, ledger_balance, held_balance, status, created_at, updated_at
                        FROM ledger.accounts
                        WHERE account_type = :accountType AND shard_index = :shardIndex
                        """)
                .param("accountType", systemType.name())
                .param("shardIndex", shardIndex)
                .query(ACCOUNT_MAPPER)
                .optional()
                .orElseThrow(() -> CoreException.notFound(
                        ErrorCode.ACCOUNT_NOT_FOUND,
                        "System shard not found: " + systemType + " #" + shardIndex
                ));
    }

    @Override
    public Map<UUID, Account> lockAccountsInOrder(Collection<UUID> accountIds) {
        List<UUID> sortedIds = LockOrdering.sortUnique(accountIds);
        if (sortedIds.isEmpty()) {
            return Map.of();
        }
        List<Account> locked = jdbcClient.sql("""
                        SELECT id, user_id, account_number, holder_name, account_type, shard_index,
                               currency, ledger_balance, held_balance, status, created_at, updated_at
                        FROM ledger.accounts
                        WHERE id IN (:ids)
                        ORDER BY id::text ASC
                        FOR UPDATE
                        """)
                .param("ids", sortedIds)
                .query(ACCOUNT_MAPPER)
                .list();

        Map<UUID, Account> byId = new LinkedHashMap<>();
        for (Account account : locked) {
            byId.put(account.id(), account);
        }
        for (UUID requestedId : sortedIds) {
            if (!byId.containsKey(requestedId)) {
                throw CoreException.notFound(
                        ErrorCode.ACCOUNT_NOT_FOUND,
                        "Account not found: " + requestedId
                );
            }
        }
        return byId;
    }

    @Override
    public UUID postJournal(JournalCommand command) {
        return transactionTemplate.execute(status -> {
            List<UUID> accountIds = command.legs().stream()
                    .map(PostingLeg::accountId)
                    .toList();
            Map<UUID, Account> lockedAccounts = lockAccountsInOrder(accountIds);
            return executeJournalInsert(command, lockedAccounts);
        });
    }

    @Override
    public Hold placeHold(UUID accountId, HoldReferenceType refType, UUID refId, long amountVnd, Instant expiresAt) {
        if (amountVnd <= 0) {
            throw CoreException.unprocessable(ErrorCode.VALIDATION_ERROR, "Hold amount must be positive");
        }
        return transactionTemplate.execute(status -> {
            Account account = lockAccountsInOrder(List.of(accountId)).get(accountId);
            account.assertActive();
            if (account.availableBalance() < amountVnd) {
                throw CoreException.unprocessable(
                        ErrorCode.INSUFFICIENT_FUNDS,
                        "Insufficient available balance to hold " + amountVnd + " VND"
                );
            }

            jdbcClient.sql("""
                            UPDATE ledger.accounts
                            SET held_balance = held_balance + :amount,
                                updated_at = NOW()
                            WHERE id = :accountId
                            """)
                    .param("amount", amountVnd)
                    .param("accountId", accountId)
                    .update();

            UUID holdId = UUID.randomUUID();
            jdbcClient.sql("""
                            INSERT INTO ledger.holds (
                                id, account_id, reference_type, reference_id, amount_vnd, status, expires_at
                            )
                            VALUES (:id, :accountId, :refType, :refId, :amount, 'ACTIVE', :expiresAt)
                            """)
                    .param("id", holdId)
                    .param("accountId", accountId)
                    .param("refType", refType.name())
                    .param("refId", refId)
                    .param("amount", amountVnd)
                    .param("expiresAt", expiresAt != null ? Timestamp.from(expiresAt) : null)
                    .update();

            return findHoldById(holdId);
        });
    }

    @Override
    public UUID captureHold(UUID holdId, JournalCommand settlementJournal) {
        return transactionTemplate.execute(status -> {
            Hold hold = lockHoldForUpdate(holdId);
            hold.status().assertCanTransitionTo(HoldStatus.CAPTURED);

            List<UUID> accountIds = new java.util.ArrayList<>(
                    settlementJournal.legs().stream().map(PostingLeg::accountId).toList()
            );
            accountIds.add(hold.accountId());
            Map<UUID, Account> lockedAccounts = lockAccountsInOrder(accountIds);

            jdbcClient.sql("""
                            UPDATE ledger.holds
                            SET status = 'CAPTURED',
                                resolved_at = NOW()
                            WHERE id = :holdId
                            """)
                    .param("holdId", holdId)
                    .update();

            // Decrement held_balance BEFORE posting ledger_balance debits so chk_casa_balances stays satisfied.
            jdbcClient.sql("""
                            UPDATE ledger.accounts
                            SET held_balance = held_balance - :amount,
                                updated_at = NOW()
                            WHERE id = :accountId
                            """)
                    .param("amount", hold.amountVnd())
                    .param("accountId", hold.accountId())
                    .update();

            Account heldAccount = lockedAccounts.get(hold.accountId());
            Account updatedHeldAccount = new Account(
                    heldAccount.id(),
                    heldAccount.userId(),
                    heldAccount.accountNumber(),
                    heldAccount.holderName(),
                    heldAccount.accountType(),
                    heldAccount.shardIndex(),
                    heldAccount.currency(),
                    heldAccount.ledgerBalance(),
                    heldAccount.heldBalance() - hold.amountVnd(),
                    heldAccount.status(),
                    heldAccount.createdAt(),
                    heldAccount.updatedAt()
            );
            Map<UUID, Account> refreshedAccounts = new LinkedHashMap<>(lockedAccounts);
            refreshedAccounts.put(hold.accountId(), updatedHeldAccount);

            return executeJournalInsert(settlementJournal, refreshedAccounts);
        });
    }

    @Override
    public void releaseHold(UUID holdId, HoldStatus terminalStatus) {
        if (terminalStatus != HoldStatus.RELEASED && terminalStatus != HoldStatus.EXPIRED) {
            throw CoreException.conflict(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Release must target RELEASED or EXPIRED, got: " + terminalStatus
            );
        }
        transactionTemplate.executeWithoutResult(status -> {
            Hold hold = lockHoldForUpdate(holdId);
            hold.status().assertCanTransitionTo(terminalStatus);
            lockAccountsInOrder(List.of(hold.accountId()));

            jdbcClient.sql("""
                            UPDATE ledger.holds
                            SET status = :status,
                                resolved_at = NOW()
                            WHERE id = :holdId
                            """)
                    .param("status", terminalStatus.name())
                    .param("holdId", holdId)
                    .update();

            jdbcClient.sql("""
                            UPDATE ledger.accounts
                            SET held_balance = held_balance - :amount,
                                updated_at = NOW()
                            WHERE id = :accountId
                            """)
                    .param("amount", hold.amountVnd())
                    .param("accountId", hold.accountId())
                    .update();
        });
    }

    @Override
    public void appendOutboxEvent(UUID aggregateId, String eventType, String payloadJson) {
        jdbcClient.sql("""
                        INSERT INTO ledger.outbox_events (id, aggregate_id, event_type, payload)
                        VALUES (:id, :aggregateId, :eventType, CAST(:payload AS jsonb))
                        """)
                .param("id", UUID.randomUUID())
                .param("aggregateId", aggregateId)
                .param("eventType", eventType)
                .param("payload", payloadJson)
                .update();
    }

    private UUID executeJournalInsert(JournalCommand command, Map<UUID, Account> lockedAccounts) {
        Map<UUID, Long> runningBalances = new HashMap<>();
        for (Account acc : lockedAccounts.values()) {
            acc.assertActive();
            runningBalances.put(acc.id(), acc.ledgerBalance());
        }

        UUID journalId = UUID.randomUUID();
        jdbcClient.sql("""
                        INSERT INTO ledger.journal_entries (id, reference_type, reference_id, description, initiated_by)
                        VALUES (:id, :refType, :refId, :description, :initiatedBy)
                        """)
                .param("id", journalId)
                .param("refType", command.referenceType().name())
                .param("refId", command.referenceId())
                .param("description", command.description())
                .param("initiatedBy", command.initiatedBy().name())
                .update();

        for (PostingLeg leg : command.legs()) {
            Account account = lockedAccounts.get(leg.accountId());
            long newBalance = runningBalances.get(leg.accountId()) + leg.signedAmount();
            if (account.isCasa() && newBalance < account.heldBalance()) {
                throw CoreException.unprocessable(
                        ErrorCode.INSUFFICIENT_FUNDS,
                        "Insufficient available balance on account " + account.accountNumber()
                );
            }
            runningBalances.put(leg.accountId(), newBalance);

            jdbcClient.sql("""
                            INSERT INTO ledger.ledger_postings (
                                id, journal_id, account_id, entry_type, amount, balance_after
                            )
                            VALUES (:id, :journalId, :accountId, :entryType, :amount, :balanceAfter)
                            """)
                    .param("id", UUID.randomUUID())
                    .param("journalId", journalId)
                    .param("accountId", leg.accountId())
                    .param("entryType", leg.entryType().name())
                    .param("amount", leg.signedAmount())
                    .param("balanceAfter", newBalance)
                    .update();
        }

        for (Map.Entry<UUID, Long> updated : runningBalances.entrySet()) {
            Account original = lockedAccounts.get(updated.getKey());
            if (original.ledgerBalance() != updated.getValue()) {
                jdbcClient.sql("""
                                UPDATE ledger.accounts
                                SET ledger_balance = :balance,
                                    updated_at = NOW()
                                WHERE id = :accountId
                                """)
                        .param("balance", updated.getValue())
                        .param("accountId", updated.getKey())
                        .update();
            }
        }

        return journalId;
    }

    private Hold lockHoldForUpdate(UUID holdId) {
        return jdbcClient.sql("""
                        SELECT id, account_id, reference_type, reference_id, amount_vnd,
                               status, expires_at, created_at, resolved_at
                        FROM ledger.holds
                        WHERE id = :holdId
                        FOR UPDATE
                        """)
                .param("holdId", holdId)
                .query(HOLD_MAPPER)
                .optional()
                .orElseThrow(() -> CoreException.notFound(ErrorCode.VALIDATION_ERROR, "Hold not found: " + holdId));
    }

    private Hold findHoldById(UUID holdId) {
        return jdbcClient.sql("""
                        SELECT id, account_id, reference_type, reference_id, amount_vnd,
                               status, expires_at, created_at, resolved_at
                        FROM ledger.holds
                        WHERE id = :holdId
                        """)
                .param("holdId", holdId)
                .query(HOLD_MAPPER)
                .single();
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }

    private static String generateCasaNumber(UUID userId) {
        long suffix = Math.floorMod(userId.getMostSignificantBits() ^ userId.getLeastSignificantBits(), 10_000_000_000L);
        return "1900" + String.format("%010d", suffix);
    }
}
