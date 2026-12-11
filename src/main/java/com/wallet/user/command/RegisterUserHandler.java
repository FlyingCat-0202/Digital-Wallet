package com.wallet.user.command;

import com.wallet.common.DuplicateResourceException;
import com.wallet.user.domain.User;
import com.wallet.user.domain.UserRepository;
import com.wallet.wallet.domain.Wallet;
import com.wallet.wallet.domain.WalletRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class RegisterUserHandler {

    private static final String DEFAULT_CURRENCY = "VND";

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final PasswordEncoder passwordEncoder;

    public RegisterUserHandler(
            UserRepository userRepository,
            WalletRepository walletRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public RegisterUserResult handle(RegisterUserCommand command) {
        if (userRepository.existsByPhoneNumber(command.phoneNumber())) {
            throw new DuplicateResourceException("Phone number is already registered");
        }

        UUID userId = UUID.randomUUID();
        String passwordHash = passwordEncoder.encode(command.password());
        User user = new User(userId, command.phoneNumber(), command.fullName(), passwordHash);
        userRepository.save(user);

        UUID walletId = UUID.randomUUID();
        Wallet wallet = new Wallet(walletId, userId, DEFAULT_CURRENCY);
        walletRepository.save(wallet);

        return new RegisterUserResult(
                user.getId(),
                wallet.getId(),
                user.getPhoneNumber(),
                user.getFullName(),
                wallet.getCurrency()
        );
    }
}
