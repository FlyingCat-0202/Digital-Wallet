package com.wallet;

import com.wallet.user.command.RegisterUserCommand;
import com.wallet.user.command.RegisterUserHandler;
import com.wallet.user.command.RegisterUserResult;
import com.wallet.user.domain.UserRepository;
import com.wallet.wallet.command.TopUpMoneyCommand;
import com.wallet.wallet.command.TopUpMoneyHandler;
import com.wallet.wallet.command.TopUpMoneyResult;
import com.wallet.wallet.domain.EntryType;
import com.wallet.wallet.domain.LedgerEntry;
import com.wallet.wallet.domain.LedgerEntryRepository;
import com.wallet.wallet.domain.TransactionRepository;
import com.wallet.wallet.domain.WalletRepository;
import com.wallet.wallet.query.WalletQueryService;
import com.wallet.wallet.query.WalletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class TopUpMoneyTests {

    @Autowired
    private RegisterUserHandler registerUserHandler;

    @Autowired
    private TopUpMoneyHandler topUpMoneyHandler;

    @Autowired
    private WalletQueryService walletQueryService;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private UserRepository userRepository;

    private final List<UUID> createdTransactionIds = new ArrayList<>();
    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (UUID txId : createdTransactionIds) {
            ledgerEntryRepository.deleteAll(ledgerEntryRepository.findByTransactionId(txId));
            transactionRepository.deleteById(txId);
        }
        createdTransactionIds.clear();

        for (UUID userId : createdUserIds) {
            walletRepository.findByUserId(userId).ifPresent(walletRepository::delete);
            userRepository.deleteById(userId);
        }
        createdUserIds.clear();
    }

    @Test
    void topUpCreditsWalletAndWritesLedgerEntry() {
        RegisterUserResult user = registerUserHandler.handle(
                new RegisterUserCommand("0911111111", "TopUp User", "secret123")
        );
        createdUserIds.add(user.userId());

        TopUpMoneyResult result = topUpMoneyHandler.handle(new TopUpMoneyCommand(
                user.userId(),
                new BigDecimal("100000"),
                "topup-" + UUID.randomUUID(),
                "Bank transfer"
        ));
        createdTransactionIds.add(result.transactionId());

        assertThat(result.newBalance()).isEqualByComparingTo("100000");
        assertThat(result.status()).isEqualTo("COMPLETED");

        WalletResponse wallet = walletQueryService.getByUserId(user.userId());
        assertThat(wallet.balance()).isEqualByComparingTo("100000");

        List<LedgerEntry> entries = ledgerEntryRepository.findByTransactionId(result.transactionId());
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().getEntryType()).isEqualTo(EntryType.CREDIT);
        assertThat(entries.getFirst().getBalanceAfter()).isEqualByComparingTo("100000");
    }

    @Test
    void duplicateIdempotencyKeyDoesNotDoubleCredit() {
        RegisterUserResult user = registerUserHandler.handle(
                new RegisterUserCommand("0912222222", "Retry User", "secret123")
        );
        createdUserIds.add(user.userId());

        String key = "topup-retry-" + UUID.randomUUID();
        TopUpMoneyCommand command = new TopUpMoneyCommand(
                user.userId(),
                new BigDecimal("50000"),
                key,
                "Retry test"
        );

        TopUpMoneyResult first = topUpMoneyHandler.handle(command);
        createdTransactionIds.add(first.transactionId());

        TopUpMoneyResult second = topUpMoneyHandler.handle(command);

        assertThat(second.transactionId()).isEqualTo(first.transactionId());
        assertThat(second.newBalance()).isEqualByComparingTo("50000");

        WalletResponse wallet = walletQueryService.getByUserId(user.userId());
        assertThat(wallet.balance()).isEqualByComparingTo("50000");
    }
}
