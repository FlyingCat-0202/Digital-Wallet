package com.wallet.wallet.query;

import java.util.List;
import java.util.UUID;

public record TransactionHistoryResponse(
        UUID userId,
        UUID walletId,
        int page,
        int size,
        List<TransactionHistoryItem> items
) {
}
