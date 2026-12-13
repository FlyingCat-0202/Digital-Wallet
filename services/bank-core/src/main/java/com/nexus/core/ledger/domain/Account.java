package com.nexus.core.ledger.domain;

import com.nexus.core.common.CoreException;
import com.nexus.core.common.ErrorCode;

import java.time.Instant;
import java.util.UUID;

public record Account(
        UUID id,
        UUID userId,
        String accountNumber,
        String holderName,
        AccountType accountType,
        Integer shardIndex,
        String currency,
        long ledgerBalance,
        long heldBalance,
        AccountStatus status,
        Instant createdAt,
        Instant updatedAt
) {

    public long availableBalance() {
        return ledgerBalance - heldBalance;
    }

    public boolean isCasa() {
        return accountType == AccountType.CASA;
    }

    public void assertActive() {
        if (status != AccountStatus.ACTIVE) {
            throw CoreException.unprocessable(
                    ErrorCode.ACCOUNT_NOT_ACTIVE,
                    "Account " + accountNumber + " is not active (status=" + status + ")"
            );
        }
    }
}
