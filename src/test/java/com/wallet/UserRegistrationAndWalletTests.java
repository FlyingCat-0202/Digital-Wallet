package com.wallet;

import com.wallet.common.DuplicateResourceException;
import com.wallet.user.command.RegisterUserCommand;
import com.wallet.user.command.RegisterUserHandler;
import com.wallet.user.command.RegisterUserResult;
import com.wallet.user.domain.UserRepository;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class UserRegistrationAndWalletTests {

    @Autowired
    private RegisterUserHandler registerUserHandler;

    @Autowired
    private WalletQueryService walletQueryService;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private UserRepository userRepository;

    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (UUID userId : createdUserIds) {
            walletRepository.findByUserId(userId).ifPresent(walletRepository::delete);
            userRepository.deleteById(userId);
        }
        createdUserIds.clear();
    }

    @Test
    void registerUserCreatesWalletWithZeroBalance() {
        RegisterUserCommand command = new RegisterUserCommand("0901234567", "Nguyen Van A", "secret123");

        RegisterUserResult result = registerUserHandler.handle(command);
        createdUserIds.add(result.userId());

        assertThat(result.userId()).isNotNull();
        assertThat(result.walletId()).isNotNull();
        assertThat(result.currency()).isEqualTo("VND");

        WalletResponse wallet = walletQueryService.getByUserId(result.userId());
        assertThat(wallet.walletId()).isEqualTo(result.walletId());
        assertThat(wallet.balance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(wallet.status()).isEqualTo("ACTIVE");
    }

    @Test
    void duplicatePhoneNumberIsRejected() {
        RegisterUserCommand command = new RegisterUserCommand("0909998888", "User One", "secret123");
        RegisterUserResult result = registerUserHandler.handle(command);
        createdUserIds.add(result.userId());

        assertThatThrownBy(() -> registerUserHandler.handle(command))
                .isInstanceOf(DuplicateResourceException.class);
    }
}
