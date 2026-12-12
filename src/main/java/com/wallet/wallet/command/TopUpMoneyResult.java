package com.wallet.wallet.command;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TopUpMoneyResult(
        UUID transactionId,
        UUID walletId,
        BigDecimal amount,
        BigDecimal newBalance,
        String currency,
        String status,
        Instant createdAt
) {
}