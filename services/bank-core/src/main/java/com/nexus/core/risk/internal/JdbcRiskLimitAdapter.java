package com.nexus.core.risk.internal;

import com.nexus.core.common.CoreException;
import com.nexus.core.common.ErrorCode;
import com.nexus.core.risk.api.RiskLimitPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@Service
public class JdbcRiskLimitAdapter implements RiskLimitPort {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final JdbcClient jdbcClient;

    public JdbcRiskLimitAdapter(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void initializeDefaultLimits(UUID accountId) {
        jdbcClient.sql("""
                        INSERT INTO risk.account_limits (account_id)
                        VALUES (:accountId)
                        ON CONFLICT (account_id) DO NOTHING
                        """)
                .param("accountId", accountId)
                .update();
    }

    @Override
    public long getRemainingDailyLimitVnd(UUID accountId) {
        LocalDate usageDate = LocalDate.now(BUSINESS_ZONE);
        Long remaining = jdbcClient.sql("""
                        SELECT GREATEST(0, al.daily_limit_vnd - COALESCE(du.used_amount_vnd, 0)) AS remaining
                        FROM risk.account_limits al
                        LEFT JOIN risk.daily_usage du
                               ON du.account_id = al.account_id
                              AND du.usage_date = :usageDate
                        WHERE al.account_id = :accountId
                        """)
                .param("accountId", accountId)
                .param("usageDate", Date.valueOf(usageDate))
                .query(Long.class)
                .optional()
                .orElseThrow(() -> CoreException.notFound(
                        ErrorCode.ACCOUNT_NOT_FOUND,
                        "Risk limits not initialized for account: " + accountId
                ));
        return remaining;
    }
}
