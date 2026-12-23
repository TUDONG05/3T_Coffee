package threet.coffee.identity.controller;

import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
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

    @PutMapping(path = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserInfo uploadAvatar(@RequestParam("file") MultipartFile file) throws IOException {
        return accountService.updateAvatar(file.getBytes());
    }

    @DeleteMapping("/avatar")
    public UserInfo removeAvatar() {
        return accountService.removeAvatar();
    }

    @GetMapping("/avatar")
    public ResponseEntity<byte[]> avatar() {
        return accountService.currentAvatar()
                .map(avatar -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(avatar.getContentType()))
                        .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(1)).cachePrivate())
                        .header("X-Content-Type-Options", "nosniff")
                        .header("Content-Security-Policy", "default-src 'none'; sandbox")
                        .body(avatar.getData()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        accountService.changePassword(request.currentPassword(), request.newPassword());
    }
}
