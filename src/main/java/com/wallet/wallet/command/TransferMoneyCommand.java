package com.wallet.wallet.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferMoneyCommand(
        @NotNull(message = "Sender user id is required")
        UUID fromUserId,

        @NotNull(message = "Recipient user id is required")
        UUID toUserId,

        @NotNull(message = "Transfer amount is required")
        @Positive(message = "Transfer amount must be greater than zero")
        BigDecimal amount,

        @NotBlank(message = "Idempotency key is required")
        String idempotencyKey,

        String description
) {
}
