package com.wallet;

import com.wallet.common.BusinessRuleException;
import com.wallet.user.command.RegisterUserCommand;
import com.wallet.user.command.RegisterUserHandler;
import com.wallet.user.command.RegisterUserResult;
import com.wallet.user.domain.UserRepository;
import com.wallet.wallet.command.TopUpMoneyCommand;
import com.wallet.wallet.command.TopUpMoneyHandler;
import com.wallet.wallet.command.TopUpMoneyResult;
import com.wallet.wallet.command.TransferMoneyCommand;
import com.wallet.wallet.command.TransferMoneyHandler;
import com.wallet.wallet.command.TransferMoneyResult;
import com.wallet.wallet.domain.LedgerEntryRepository;
import com.wallet.wallet.domain.TransactionRepository;
import com.wallet.wallet.domain.WalletRepository;
import com.wallet.wallet.query.TransactionHistoryResponse;
import com.wallet.wallet.query.WalletQueryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class TransferAndHistoryTests {

    @Autowired
    private RegisterUserHandler registerUserHandler;

    @Autowired
    private TopUpMoneyHandler topUpMoneyHandler;

    @Autowired
    private TransferMoneyHandler transferMoneyHandler;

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
    void transferMovesMoneyWritesTwoLedgerEntriesAndAppearsInHistory() {
        RegisterUserResult alice = registerUserHandler.handle(
                new RegisterUserCommand("0921111111", "Alice", "secret123")
        );
        RegisterUserResult bob = registerUserHandler.handle(
                new RegisterUserCommand("0922222222", "Bob", "secret123")
        );
        createdUserIds.add(alice.userId());
        createdUserIds.add(bob.userId());

        TopUpMoneyResult topUp = topUpMoneyHandler.handle(new TopUpMoneyCommand(
                alice.userId(),
                new BigDecimal("100000"),
                "topup-" + UUID.randomUUID(),
                "Initial deposit"
        ));
        createdTransactionIds.add(topUp.transactionId());

        TransferMoneyResult transfer = transferMoneyHandler.handle(new TransferMoneyCommand(
                alice.userId(),
                bob.userId(),
                new BigDecimal("40000"),
                "transfer-" + UUID.randomUUID(),
                "Lunch split"
        ));
        createdTransactionIds.add(transfer.transactionId());

        assertThat(transfer.fromBalanceAfter()).isEqualByComparingTo("60000");
        assertThat(walletQueryService.getByUserId(alice.userId()).balance()).isEqualByComparingTo("60000");
        assertThat(walletQueryService.getByUserId(bob.userId()).balance()).isEqualByComparingTo("40000");

        TransactionHistoryResponse aliceHistory = walletQueryService.getTransactions(alice.userId(), 0, 10);
        assertThat(aliceHistory.items()).hasSize(2);
        assertThat(aliceHistory.items().getFirst().entryType()).isEqualTo("DEBIT");
        assertThat(aliceHistory.items().getFirst().amount()).isEqualByComparingTo("40000");

        TransactionHistoryResponse bobHistory = walletQueryService.getTransactions(bob.userId(), 0, 10);
        assertThat(bobHistory.items()).hasSize(1);
        assertThat(bobHistory.items().getFirst().entryType()).isEqualTo("CREDIT");
    }

    @Test
    void transferWithInsufficientBalanceIsRejected() {
        RegisterUserResult alice = registerUserHandler.handle(
                new RegisterUserCommand("0923333333", "Alice Low", "secret123")
        );
        RegisterUserResult bob = registerUserHandler.handle(
                new RegisterUserCommand("0924444444", "Bob Receiver", "secret123")
        );
        createdUserIds.add(alice.userId());
        createdUserIds.add(bob.userId());

        assertThatThrownBy(() -> transferMoneyHandler.handle(new TransferMoneyCommand(
                alice.userId(),
                bob.userId(),
                new BigDecimal("10000"),
                "transfer-fail-" + UUID.randomUUID(),
                "Should fail"
        ))).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Insufficient balance");
    }

    @Test
    void duplicateTransferIdempotencyKeyDoesNotDoubleTransfer() {
        RegisterUserResult alice = registerUserHandler.handle(
                new RegisterUserCommand("0925555555", "Alice Retry", "secret123")
        );
        RegisterUserResult bob = registerUserHandler.handle(
                new RegisterUserCommand("0926666666", "Bob Retry", "secret123")
        );
        createdUserIds.add(alice.userId());
        createdUserIds.add(bob.userId());

        TopUpMoneyResult topUp = topUpMoneyHandler.handle(new TopUpMoneyCommand(
                alice.userId(),
                new BigDecimal("100000"),
                "topup-retry-" + UUID.randomUUID(),
                "Deposit"
        ));
        createdTransactionIds.add(topUp.transactionId());

        TransferMoneyCommand command = new TransferMoneyCommand(
                alice.userId(),
                bob.userId(),
                new BigDecimal("25000"),
                "transfer-retry-" + UUID.randomUUID(),
                "Retry test"
        );

        TransferMoneyResult first = transferMoneyHandler.handle(command);
        createdTransactionIds.add(first.transactionId());

        TransferMoneyResult second = transferMoneyHandler.handle(command);

        assertThat(second.transactionId()).isEqualTo(first.transactionId());
        assertThat(walletQueryService.getByUserId(alice.userId()).balance()).isEqualByComparingTo("75000");
        assertThat(walletQueryService.getByUserId(bob.userId()).balance()).isEqualByComparingTo("25000");
    }
}
