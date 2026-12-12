package com.wallet.wallet.query;

import com.wallet.common.ResourceNotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class WalletQueryService {

    private final JdbcClient jdbcClient;

    public WalletQueryService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional(readOnly = true)
    public WalletResponse getByUserId(UUID userId) {
        return jdbcClient.sql("""
                        SELECT id AS wallet_id,
                               user_id,
                               balance,
                               currency,
                               status,
                               updated_at
                        FROM wallets
                        WHERE user_id = :userId
                        """)
                .param("userId", userId)
                .query(WalletResponse.class)
                .optional()
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for user: " + userId));
    }

    @Transactional(readOnly = true)
    public TransactionHistoryResponse getTransactions(UUID userId, int page, int size) {
        WalletResponse wallet = getByUserId(userId);
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = safePage * safeSize;

        List<TransactionHistoryItem> items = jdbcClient.sql("""
                        SELECT t.id AS transaction_id,
                               t.type,
                               t.status,
                               le.entry_type,
                               le.amount,
                               le.balance_after,
                               t.currency,
                               t.description,
                               le.created_at
                        FROM ledger_entries le
                        JOIN transactions t ON t.id = le.transaction_id
                        WHERE le.wallet_id = :walletId
                        ORDER BY le.created_at DESC
                        LIMIT :limit OFFSET :offset
                        """)
                .param("walletId", wallet.walletId())
                .param("limit", safeSize)
                .param("offset", offset)
                .query(TransactionHistoryItem.class)
                .list();

        return new TransactionHistoryResponse(userId, wallet.walletId(), safePage, safeSize, items);
    }
}
