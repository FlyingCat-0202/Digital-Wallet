package com.wallet.auth.api;

import com.wallet.auth.command.LoginCommand;
import com.wallet.auth.command.LoginHandler;
import com.wallet.auth.command.LoginResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final LoginHandler loginHandler;

    public AuthController(LoginHandler loginHandler) {
        this.loginHandler = loginHandler;
    }

    @PostMapping("/login")
    public LoginResult login(@Valid @RequestBody LoginCommand command) {
        return loginHandler.handle(command);
    }
}
