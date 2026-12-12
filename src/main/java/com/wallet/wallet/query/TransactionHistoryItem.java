package com.wallet.wallet.query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransactionHistoryItem(
        UUID transactionId,
        String type,
        String status,
        String entryType,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String currency,
        String description,
        Instant createdAt
) {
}
