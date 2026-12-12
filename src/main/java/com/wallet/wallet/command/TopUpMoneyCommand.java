package com.wallet.wallet.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record TopUpMoneyCommand(
        @NotNull(message = "User id is required")
        UUID userId,

        @NotNull(message = "Deposit amount is required")
        @Positive(message = "Deposit amount must be greater than zero")
        BigDecimal deposit,

        @NotBlank(message = "Idempotency key is required")
        String idempotencyKey,

        String description
) {
}