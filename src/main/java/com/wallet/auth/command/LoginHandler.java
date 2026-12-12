package com.wallet.auth.command;

import com.wallet.auth.JwtService;
import com.wallet.common.BusinessRuleException;
import com.wallet.user.domain.User;
import com.wallet.user.domain.UserRepository;
import com.wallet.user.domain.UserStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoginHandler {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public LoginHandler(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional(readOnly = true)
    public LoginResult handle(LoginCommand command) {
        User user = userRepository.findByPhoneNumber(command.phoneNumber())
                .orElseThrow(() -> new BadCredentialsException("Invalid phone number or password"));

        if (!passwordEncoder.matches(command.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid phone number or password");
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessRuleException("User account is not active");
        }

        String token = jwtService.generateToken(user.getId(), user.getPhoneNumber());
        return new LoginResult(
                user.getId(),
                token,
                "Bearer",
                jwtService.getExpirationSeconds()
        );
    }
}
