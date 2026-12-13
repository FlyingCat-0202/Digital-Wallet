package com.nexus.core.ledger.domain;

import com.nexus.core.common.CoreException;
import com.nexus.core.common.ErrorCode;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record JournalCommand(
        JournalReferenceType referenceType,
        UUID referenceId,
        String description,
        InitiatedBy initiatedBy,
        List<PostingLeg> legs
) {

    public JournalCommand {
        Objects.requireNonNull(referenceType, "referenceType is required");
        Objects.requireNonNull(referenceId, "referenceId is required");
        Objects.requireNonNull(initiatedBy, "initiatedBy is required");
        Objects.requireNonNull(legs, "legs are required");

        legs = List.copyOf(legs);
        if (legs.size() < 2) {
            throw CoreException.internal(
                    ErrorCode.UNBALANCED_JOURNAL,
                    "Journal must contain at least 2 legs, got: " + legs.size()
            );
        }
        long sum = legs.stream().mapToLong(PostingLeg::signedAmount).sum();
        if (sum != 0L) {
            throw CoreException.internal(
                    ErrorCode.UNBALANCED_JOURNAL,
                    "Journal legs must sum to 0, got: " + sum
            );
        }
    }
}
