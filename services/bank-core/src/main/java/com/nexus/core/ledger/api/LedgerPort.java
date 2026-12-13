package com.nexus.core.ledger.api;

import com.nexus.core.ledger.domain.Account;
import com.nexus.core.ledger.domain.AccountType;
import com.nexus.core.ledger.domain.Hold;
import com.nexus.core.ledger.domain.HoldReferenceType;
import com.nexus.core.ledger.domain.HoldStatus;
import com.nexus.core.ledger.domain.JournalCommand;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface LedgerPort {

    ProvisionResult provisionCasaAccount(UUID userId, String holderName);

    Optional<Account> findCasaByUserId(UUID userId);

    Optional<Account> findByAccountNumber(String accountNumber);

    Account findSystemTreasury();

    Account findSystemShardAccount(AccountType systemType, int shardIndex);

    Map<UUID, Account> lockAccountsInOrder(Collection<UUID> accountIds);

    UUID postJournal(JournalCommand command);

    Hold placeHold(UUID accountId, HoldReferenceType refType, UUID refId, long amountVnd, Instant expiresAt);

    UUID captureHold(UUID holdId, JournalCommand settlementJournal);

    void releaseHold(UUID holdId, HoldStatus terminalStatus);

    void appendOutboxEvent(UUID aggregateId, String eventType, String payloadJson);
}
