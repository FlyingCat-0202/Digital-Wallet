package com.wallet.wallet.command;

import com.wallet.common.BusinessRuleException;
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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransferMoneyHandler {

    private final WalletRepository walletRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public TransferMoneyHandler(
            WalletRepository walletRepository,
            TransactionRepository transactionRepository,
            LedgerEntryRepository ledgerEntryRepository
    ) {
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional
    public TransferMoneyResult handle(TransferMoneyCommand command) {
        Optional<Transaction> existing = transactionRepository.findByIdempotencyKey(command.idempotencyKey());
        if (existing.isPresent()) {
            return toExistingResult(existing.get());
        }

        if (command.fromUserId().equals(command.toUserId())) {
            throw new BusinessRuleException("Cannot transfer to the same wallet");
        }

        // Lock both wallets in deterministic UUID order to prevent deadlocks on concurrent transfers.
        UUID firstUserId = command.fromUserId().compareTo(command.toUserId()) < 0
                ? command.fromUserId()
                : command.toUserId();
        UUID secondUserId = firstUserId.equals(command.fromUserId())
                ? command.toUserId()
                : command.fromUserId();

        Wallet firstWallet = lockWallet(firstUserId);
        Wallet secondWallet = lockWallet(secondUserId);

        Wallet fromWallet = firstWallet.getUserId().equals(command.fromUserId()) ? firstWallet : secondWallet;
        Wallet toWallet = firstWallet.getUserId().equals(command.toUserId()) ? firstWallet : secondWallet;

        if (!fromWallet.getCurrency().equals(toWallet.getCurrency())) {
            throw new BusinessRuleException("Currency mismatch between wallets");
        }

        fromWallet.debit(command.amount());
        toWallet.credit(command.amount());
        walletRepository.save(fromWallet);
        walletRepository.save(toWallet);

        String description = (command.description() != null && !command.description().isBlank())
                ? command.description()
                : "P2P wallet transfer";

        Transaction transaction = new Transaction(
                UUID.randomUUID(),
                command.idempotencyKey(),
                TransactionType.TRANSFER,
                TransactionStatus.COMPLETED,
                command.amount(),
                fromWallet.getCurrency(),
                description
        );
        transactionRepository.save(transaction);

        LedgerEntry debitEntry = new LedgerEntry(
                UUID.randomUUID(),
                transaction.getId(),
                fromWallet.getId(),
                EntryType.DEBIT,
                command.amount(),
                fromWallet.getBalance()
        );
        LedgerEntry creditEntry = new LedgerEntry(
                UUID.randomUUID(),
                transaction.getId(),
                toWallet.getId(),
                EntryType.CREDIT,
                command.amount(),
                toWallet.getBalance()
        );
        ledgerEntryRepository.saveAll(List.of(debitEntry, creditEntry));

        return new TransferMoneyResult(
                transaction.getId(),
                fromWallet.getId(),
                toWallet.getId(),
                transaction.getAmount(),
                fromWallet.getBalance(),
                transaction.getCurrency(),
                transaction.getStatus().name(),
                transaction.getCreatedAt()
        );
    }

    private Wallet lockWallet(UUID userId) {
        return walletRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for user: " + userId));
    }

    private TransferMoneyResult toExistingResult(Transaction transaction) {
        List<LedgerEntry> entries = ledgerEntryRepository.findByTransactionId(transaction.getId());
        LedgerEntry debit = entries.stream()
                .filter(e -> e.getEntryType() == EntryType.DEBIT)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing debit ledger entry for transaction: " + transaction.getId()));
        LedgerEntry credit = entries.stream()
                .filter(e -> e.getEntryType() == EntryType.CREDIT)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing credit ledger entry for transaction: " + transaction.getId()));

        return new TransferMoneyResult(
                transaction.getId(),
                debit.getWalletId(),
                credit.getWalletId(),
                transaction.getAmount(),
                debit.getBalanceAfter(),
                transaction.getCurrency(),
                transaction.getStatus().name(),
                transaction.getCreatedAt()
        );
    }
}
