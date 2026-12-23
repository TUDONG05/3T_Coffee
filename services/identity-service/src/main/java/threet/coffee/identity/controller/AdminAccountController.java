package threet.coffee.identity.controller;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import threet.coffee.identity.dto.UserDtos.AccountSummary;
import threet.coffee.identity.dto.UserDtos.PageResponse;
import threet.coffee.identity.dto.UserDtos.RoleUpdateRequest;
import threet.coffee.identity.dto.UserDtos.StatusUpdateRequest;
import threet.coffee.identity.service.AccountService;

@RestController
@RequestMapping("/api/users")
public class AdminAccountController {

    private final AccountService accountService;

    public AdminAccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public PageResponse list(@RequestParam(defaultValue = "") String q,
                             @RequestParam(defaultValue = "") String role,
                             @RequestParam(defaultValue = "") String status,
                             @RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "20") int size) {
        return accountService.listAccounts(q, role, status, page, Math.min(size, 100));
    }

    @PutMapping("/{id}/status")
    public AccountSummary updateStatus(@PathVariable long id, @Valid @RequestBody StatusUpdateRequest request) {
        return accountService.updateStatus(id, request);
    }

    @PutMapping("/{id}/role")
    public AccountSummary updateRole(@PathVariable long id, @Valid @RequestBody RoleUpdateRequest request) {
        return accountService.updateRole(id, request);
    }
}
