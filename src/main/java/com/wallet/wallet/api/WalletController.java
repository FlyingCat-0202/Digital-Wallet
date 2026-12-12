package com.wallet.wallet.api;

import com.wallet.wallet.command.TopUpMoneyCommand;
import com.wallet.wallet.command.TopUpMoneyHandler;
import com.wallet.wallet.command.TopUpMoneyResult;
import com.wallet.wallet.query.WalletQueryService;
import com.wallet.wallet.query.WalletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/wallets")
public class WalletController {

    private final WalletQueryService walletQueryService;
    private final TopUpMoneyHandler topUpMoneyHandler;

    public WalletController(WalletQueryService walletQueryService, TopUpMoneyHandler topUpMoneyHandler) {
        this.walletQueryService = walletQueryService;
        this.topUpMoneyHandler = topUpMoneyHandler;
    }

    @GetMapping("/{userId}")
    public WalletResponse getWallet(@PathVariable UUID userId) {
        return walletQueryService.getByUserId(userId);
    }

    @PostMapping("/topup")
    public TopUpMoneyResult topUp(@Valid @RequestBody TopUpMoneyCommand command) {
        return topUpMoneyHandler.handle(command);
    }
}
