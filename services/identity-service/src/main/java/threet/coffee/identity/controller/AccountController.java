package threet.coffee.identity.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import threet.coffee.identity.dto.AuthDtos.UserInfo;
import threet.coffee.identity.dto.UserDtos.ChangePasswordRequest;
import threet.coffee.identity.dto.UserDtos.UpdateProfileRequest;
import threet.coffee.identity.service.AccountService;

@RestController
@RequestMapping("/api/users/me")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public UserInfo me() {
        return accountService.currentUser();
    }

    @GetMapping("/session")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void validateSession() {
        // JwtAuthFilter validates the current account and access version.
    }

    @PutMapping
    public UserInfo updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        return accountService.updateProfile(request);
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        accountService.changePassword(request.currentPassword(), request.newPassword());
    }
}
