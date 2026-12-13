package com.nexus.core.ledger.domain;

import java.time.Instant;
import java.util.UUID;

public record Hold(
        UUID id,
        UUID accountId,
        HoldReferenceType referenceType,
        UUID referenceId,
        long amountVnd,
        HoldStatus status,
        Instant expiresAt,
        Instant createdAt,
        Instant resolvedAt
) {
}
