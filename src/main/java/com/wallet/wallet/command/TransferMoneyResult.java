package com.wallet.wallet.command;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransferMoneyResult(
        UUID transactionId,
        UUID fromWalletId,
        UUID toWalletId,
        BigDecimal amount,
        BigDecimal fromBalanceAfter,
        String currency,
        String status,
        Instant createdAt
) {
}
