package com.wallet.wallet.query;

import com.wallet.common.ResourceNotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
}
