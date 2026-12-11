package com.wallet.user.command;

import java.util.UUID;

public record RegisterUserResult(
        UUID userId,
        UUID walletId,
        String phoneNumber,
        String fullName,
        String currency
) {
}
