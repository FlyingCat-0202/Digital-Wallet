package com.wallet;

import com.wallet.auth.JwtService;
import com.wallet.auth.command.LoginCommand;
import com.wallet.auth.command.LoginHandler;
import com.wallet.auth.command.LoginResult;
import com.wallet.user.command.RegisterUserCommand;
import com.wallet.user.command.RegisterUserHandler;
import com.wallet.user.command.RegisterUserResult;
import com.wallet.user.domain.UserRepository;
import com.wallet.wallet.domain.WalletRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.BadCredentialsException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class AuthAndSecurityTests {

    @Autowired
    private RegisterUserHandler registerUserHandler;

    @Autowired
    private LoginHandler loginHandler;

    @Autowired
    private JwtService jwtService;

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
    void loginReturnsValidJwtTokenForRegisteredUser() {
        RegisterUserResult registered = registerUserHandler.handle(
                new RegisterUserCommand("0931111111", "Auth User", "secret123")
        );
        createdUserIds.add(registered.userId());

        LoginResult login = loginHandler.handle(new LoginCommand("0931111111", "secret123"));

        assertThat(login.userId()).isEqualTo(registered.userId());
        assertThat(login.tokenType()).isEqualTo("Bearer");
        assertThat(login.accessToken()).isNotBlank();
        assertThat(jwtService.extractUserId(login.accessToken())).isEqualTo(registered.userId());
    }

    @Test
    void loginWithWrongPasswordThrowsBadCredentials() {
        RegisterUserResult registered = registerUserHandler.handle(
                new RegisterUserCommand("0932222222", "Wrong Pass User", "secret123")
        );
        createdUserIds.add(registered.userId());

        assertThatThrownBy(() -> loginHandler.handle(new LoginCommand("0932222222", "wrong-pass")))
                .isInstanceOf(BadCredentialsException.class);
    }
}
