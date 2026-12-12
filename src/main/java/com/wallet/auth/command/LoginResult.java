package com.wallet.auth.command;

import java.util.UUID;

public record LoginResult(
        UUID userId,
        String accessToken,
        String tokenType,
        long expiresInSeconds
) {
}
