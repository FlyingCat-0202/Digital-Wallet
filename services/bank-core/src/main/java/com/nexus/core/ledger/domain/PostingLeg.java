package com.nexus.core.ledger.domain;

import com.nexus.core.common.CoreException;
import com.nexus.core.common.ErrorCode;

import java.util.Objects;
import java.util.UUID;

public record PostingLeg(
        UUID accountId,
        EntryType entryType,
        long signedAmount
) {

    public PostingLeg {
        Objects.requireNonNull(accountId, "accountId is required");
        Objects.requireNonNull(entryType, "entryType is required");
        if (entryType == EntryType.DEBIT && signedAmount >= 0) {
            throw CoreException.internal(
                    ErrorCode.UNBALANCED_JOURNAL,
                    "DEBIT leg must have negative amount, got: " + signedAmount
            );
        }
        if (entryType == EntryType.CREDIT && signedAmount <= 0) {
            throw CoreException.internal(
                    ErrorCode.UNBALANCED_JOURNAL,
                    "CREDIT leg must have positive amount, got: " + signedAmount
            );
        }
    }

    public static PostingLeg debit(UUID accountId, long positiveAmountVnd) {
        if (positiveAmountVnd <= 0) {
            throw CoreException.internal(ErrorCode.VALIDATION_ERROR, "Debit magnitude must be positive");
        }
        return new PostingLeg(accountId, EntryType.DEBIT, -positiveAmountVnd);
    }

    public static PostingLeg credit(UUID accountId, long positiveAmountVnd) {
        if (positiveAmountVnd <= 0) {
            throw CoreException.internal(ErrorCode.VALIDATION_ERROR, "Credit magnitude must be positive");
        }
        return new PostingLeg(accountId, EntryType.CREDIT, positiveAmountVnd);
    }
}
