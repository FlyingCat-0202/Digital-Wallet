package com.wallet.user.api;

import com.wallet.user.command.RegisterUserCommand;
import com.wallet.user.command.RegisterUserHandler;
import com.wallet.user.command.RegisterUserResult;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final RegisterUserHandler registerUserHandler;

    public UserController(RegisterUserHandler registerUserHandler) {
        this.registerUserHandler = registerUserHandler;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterUserResult register(@Valid @RequestBody RegisterUserCommand command) {
        return registerUserHandler.handle(command);
    }
}
