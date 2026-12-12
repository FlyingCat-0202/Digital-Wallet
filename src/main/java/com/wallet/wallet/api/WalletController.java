package com.wallet.wallet.api;

import com.wallet.wallet.command.TopUpMoneyCommand;
import com.wallet.wallet.command.TopUpMoneyHandler;
import com.wallet.wallet.command.TopUpMoneyResult;
import com.wallet.wallet.command.TransferMoneyCommand;
import com.wallet.wallet.command.TransferMoneyHandler;
import com.wallet.wallet.command.TransferMoneyResult;
import com.wallet.wallet.query.TransactionHistoryResponse;
import com.wallet.wallet.query.WalletQueryService;
import com.wallet.wallet.query.WalletResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/wallets")
public class WalletController {

    private final WalletQueryService walletQueryService;
    private final TopUpMoneyHandler topUpMoneyHandler;
    private final TransferMoneyHandler transferMoneyHandler;

    public WalletController(
            WalletQueryService walletQueryService,
            TopUpMoneyHandler topUpMoneyHandler,
            TransferMoneyHandler transferMoneyHandler
    ) {
        this.walletQueryService = walletQueryService;
        this.topUpMoneyHandler = topUpMoneyHandler;
        this.transferMoneyHandler = transferMoneyHandler;
    }

    @GetMapping("/me")
    public WalletResponse getMyWallet(@AuthenticationPrincipal UUID currentUserId) {
        return walletQueryService.getByUserId(currentUserId);
    }

    @GetMapping("/{userId}")
    public WalletResponse getWallet(
            @PathVariable UUID userId,
            @AuthenticationPrincipal UUID currentUserId
    ) {
        requireOwner(userId, currentUserId);
        return walletQueryService.getByUserId(userId);
    }

    @GetMapping("/me/transactions")
    public TransactionHistoryResponse getMyTransactions(
            @AuthenticationPrincipal UUID currentUserId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return walletQueryService.getTransactions(currentUserId, page, size);
    }

    @GetMapping("/{userId}/transactions")
    public TransactionHistoryResponse getTransactions(
            @PathVariable UUID userId,
            @AuthenticationPrincipal UUID currentUserId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        requireOwner(userId, currentUserId);
        return walletQueryService.getTransactions(userId, page, size);
    }

    @PostMapping("/topup")
    public TopUpMoneyResult topUp(
            @Valid @RequestBody TopUpMoneyCommand command,
            @AuthenticationPrincipal UUID currentUserId
    ) {
        requireOwner(command.userId(), currentUserId);
        return topUpMoneyHandler.handle(command);
    }

    @PostMapping("/transfer")
    public TransferMoneyResult transfer(
            @Valid @RequestBody TransferMoneyCommand command,
            @AuthenticationPrincipal UUID currentUserId
    ) {
        requireOwner(command.fromUserId(), currentUserId);
        return transferMoneyHandler.handle(command);
    }

    private void requireOwner(UUID targetUserId, UUID currentUserId) {
        if (!targetUserId.equals(currentUserId)) {
            throw new AccessDeniedException("You can only access your own wallet");
        }
    }
}
