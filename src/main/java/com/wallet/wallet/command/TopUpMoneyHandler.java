package com.wallet.wallet.command;

import com.wallet.common.ResourceNotFoundException;
import com.wallet.wallet.domain.EntryType;
import com.wallet.wallet.domain.LedgerEntry;
import com.wallet.wallet.domain.LedgerEntryRepository;
import com.wallet.wallet.domain.Transaction;
import com.wallet.wallet.domain.TransactionRepository;
import com.wallet.wallet.domain.TransactionStatus;
import com.wallet.wallet.domain.TransactionType;
import com.wallet.wallet.domain.Wallet;
import com.wallet.wallet.domain.WalletRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class TopUpMoneyHandler {

    private final WalletRepository walletRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public TopUpMoneyHandler(
            WalletRepository walletRepository,
            TransactionRepository transactionRepository,
            LedgerEntryRepository ledgerEntryRepository
    ) {
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional
    public TopUpMoneyResult handle(TopUpMoneyCommand command) {
        Optional<Transaction> existing = transactionRepository.findByIdempotencyKey(command.idempotencyKey());
        if (existing.isPresent()) {
            return toExistingResult(existing.get());
        }

        Wallet wallet = walletRepository.findByUserIdForUpdate(command.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for user: " + command.userId()));

        wallet.credit(command.deposit());
        walletRepository.save(wallet);

        String description = (command.description() != null && !command.description().isBlank())
                ? command.description()
                : "Wallet top-up";

        Transaction transaction = new Transaction(
                UUID.randomUUID(),
                command.idempotencyKey(),
                TransactionType.TOP_UP,
                TransactionStatus.COMPLETED,
                command.deposit(),
                wallet.getCurrency(),
                description
        );
        transactionRepository.save(transaction);

        LedgerEntry entry = new LedgerEntry(
                UUID.randomUUID(),
                transaction.getId(),
                wallet.getId(),
                EntryType.CREDIT,
                command.deposit(),
                wallet.getBalance()
        );
        ledgerEntryRepository.save(entry);

        return new TopUpMoneyResult(
                transaction.getId(),
                wallet.getId(),
                transaction.getAmount(),
                wallet.getBalance(),
                transaction.getCurrency(),
                transaction.getStatus().name(),
                transaction.getCreatedAt()
        );
    }

    private TopUpMoneyResult toExistingResult(Transaction transaction) {
        LedgerEntry entry = ledgerEntryRepository.findByTransactionId(transaction.getId()).stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing ledger entry for transaction: " + transaction.getId()));

        return new TopUpMoneyResult(
                transaction.getId(),
                entry.getWalletId(),
                transaction.getAmount(),
                entry.getBalanceAfter(),
                transaction.getCurrency(),
                transaction.getStatus().name(),
                transaction.getCreatedAt()
        );
    }
}
