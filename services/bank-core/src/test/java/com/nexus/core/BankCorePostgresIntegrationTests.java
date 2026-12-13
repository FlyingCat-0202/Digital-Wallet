package com.nexus.core;

import com.nexus.core.common.LockOrdering;
import com.nexus.core.ledger.api.ProvisionResult;
import com.nexus.core.ledger.domain.Account;
import com.nexus.core.ledger.domain.AccountType;
import com.nexus.core.ledger.domain.Hold;
import com.nexus.core.ledger.domain.HoldReferenceType;
import com.nexus.core.ledger.domain.HoldStatus;
import com.nexus.core.ledger.domain.InitiatedBy;
import com.nexus.core.ledger.domain.JournalCommand;
import com.nexus.core.ledger.domain.JournalReferenceType;
import com.nexus.core.ledger.domain.PostingLeg;
import com.nexus.core.ledger.internal.JdbcLedgerAdapter;
import com.nexus.core.risk.internal.JdbcRiskLimitAdapter;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BankCorePostgresIntegrationTests {

    private static final String JDBC_URL = "jdbc:postgresql://localhost:5432/bank_core_db";
    private static final String DB_USER = "nexus";
    private static final String DB_PASS = "nexus_secret";

    private static JdbcClient jdbcClient;
    private static JdbcLedgerAdapter ledgerAdapter;
    private static JdbcRiskLimitAdapter riskLimitAdapter;

    @BeforeAll
    static void checkPostgresAndMigrate() {
        Assumptions.assumeTrue(isPostgresReachable(), "PostgreSQL not running on localhost:5432; skipping DB test");

        DriverManagerDataSource dataSource = new DriverManagerDataSource(JDBC_URL, DB_USER, DB_PASS);
        Flyway.configure()
                .dataSource(dataSource)
                .defaultSchema("public")
                .schemas("public", "ledger", "payment", "risk", "products")
                .locations("classpath:db/migration")
                .load()
                .migrate();

        jdbcClient = JdbcClient.create(dataSource);
        TransactionTemplate txTemplate = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        ledgerAdapter = new JdbcLedgerAdapter(jdbcClient, txTemplate);
        riskLimitAdapter = new JdbcRiskLimitAdapter(jdbcClient);
    }

    @Test
    void seededSystemAccountsAndTwoPhaseHoldCaptureWorkEndToEnd() {
        Long systemAccountsCount = jdbcClient.sql(
                        "SELECT COUNT(*) FROM ledger.accounts WHERE account_type <> 'CASA'"
                )
                .query(Long.class)
                .single();
        assertThat(systemAccountsCount).isEqualTo(49L);

        UUID userId = UUID.randomUUID();
        ProvisionResult first = ledgerAdapter.provisionCasaAccount(userId, "Nguyen Van A");
        ProvisionResult second = ledgerAdapter.provisionCasaAccount(userId, "Nguyen Van A");
        assertThat(first.alreadyExisted()).isFalse();
        assertThat(second.alreadyExisted()).isTrue();
        assertThat(second.account().id()).isEqualTo(first.account().id());

        riskLimitAdapter.initializeDefaultLimits(first.account().id());
        assertThat(riskLimitAdapter.getRemainingDailyLimitVnd(first.account().id())).isEqualTo(200_000_000L);

        Account treasury = ledgerAdapter.findSystemTreasury();
        ledgerAdapter.postJournal(new JournalCommand(
                JournalReferenceType.TREASURY_FUNDING,
                UUID.randomUUID(),
                "Initial funding",
                InitiatedBy.USER_UI,
                List.of(
                        PostingLeg.debit(treasury.id(), 20_000_000L),
                        PostingLeg.credit(first.account().id(), 20_000_000L)
                )
        ));

        UUID orderId = UUID.randomUUID();
        Hold hold = ledgerAdapter.placeHold(
                first.account().id(),
                HoldReferenceType.NAPAS_OUT,
                orderId,
                12_002_200L,
                Instant.now().plusSeconds(300)
        );
        assertThat(hold.status()).isEqualTo(HoldStatus.ACTIVE);

        Account afterHold = ledgerAdapter.findCasaByUserId(userId).orElseThrow();
        assertThat(afterHold.ledgerBalance()).isEqualTo(20_000_000L);
        assertThat(afterHold.heldBalance()).isEqualTo(12_002_200L);
        assertThat(afterHold.availableBalance()).isEqualTo(7_997_800L);

        int shard = LockOrdering.shardForOrder(orderId);
        Account napasShard = ledgerAdapter.findSystemShardAccount(AccountType.SYSTEM_NAPAS_CLEARING, shard);
        Account feeShard = ledgerAdapter.findSystemShardAccount(AccountType.SYSTEM_FEE_REVENUE, shard);

        ledgerAdapter.captureHold(hold.id(), new JournalCommand(
                JournalReferenceType.NAPAS_OUT,
                orderId,
                "Napas 3-leg capture",
                InitiatedBy.USER_UI,
                List.of(
                        PostingLeg.debit(first.account().id(), 12_002_200L),
                        PostingLeg.credit(napasShard.id(), 12_000_000L),
                        PostingLeg.credit(feeShard.id(), 2_200L)
                )
        ));

        Account afterCapture = ledgerAdapter.findCasaByUserId(userId).orElseThrow();
        assertThat(afterCapture.ledgerBalance()).isEqualTo(7_997_800L);
        assertThat(afterCapture.heldBalance()).isZero();
        assertThat(afterCapture.availableBalance()).isEqualTo(7_997_800L);
    }

    private static boolean isPostgresReachable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 5432), 500);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }
}
