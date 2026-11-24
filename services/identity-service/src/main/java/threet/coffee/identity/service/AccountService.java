package threet.coffee.identity.service;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.identity.dto.AuthDtos.UserInfo;
import threet.coffee.identity.dto.UserDtos.AccountSummary;
import threet.coffee.identity.dto.UserDtos.PageResponse;
import threet.coffee.identity.dto.UserDtos.StatusUpdateRequest;
import threet.coffee.identity.dto.UserDtos.UpdateProfileRequest;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.entity.UserStatus;
import threet.coffee.identity.exception.SelfLockException;
import threet.coffee.identity.exception.UserNotFoundException;
import threet.coffee.identity.exception.WrongCurrentPasswordException;
import threet.coffee.identity.repository.UserRepository;

@Service
public class AccountService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    public AccountService(UserRepository users, PasswordEncoder passwordEncoder, TokenService tokenService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    @Transactional(readOnly = true)
    public UserInfo currentUser() {
        User user = requireCurrentUser();
        return new UserInfo(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(), user.getDeliveryAddress(),
                List.of(user.getRole().name()), user.getGoogleSub() == null);
    }

    @Transactional
    public UserInfo updateProfile(UpdateProfileRequest request) {
        User user = requireCurrentUser();
        user.setFullName(request.fullName().trim());
        // Empty or omitted optional fields preserve the saved contact information.
        if (request.phone() != null) user.setPhone(request.phone());
        if (request.deliveryAddress() != null) user.setDeliveryAddress(request.deliveryAddress());
        users.save(user);
        return new UserInfo(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(), user.getDeliveryAddress(),
                List.of(user.getRole().name()), user.getGoogleSub() == null);
    }

    @Transactional
    public void changePassword(String currentPassword, String newPassword) {
        User user = requireCurrentUser();
        if (user.getGoogleSub() != null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new WrongCurrentPasswordException();
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        users.save(user);
    }

    @Transactional(readOnly = true)
    public PageResponse listAccounts(String query, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        if (query == null || query.isBlank()) {
            return toPageResponse(users.findAll(pageRequest));
        }
        String like = "%" + query.trim().toLowerCase() + "%";
        Specification<User> spec = (root, cq, cb) -> cb.or(
                cb.like(cb.lower(root.get("email")), like),
                cb.like(cb.lower(root.get("fullName")), like));
        return toPageResponse(users.findAll(spec, pageRequest));
    }

    private static PageResponse toPageResponse(Page<User> page) {
        return new PageResponse(page.map(AccountService::toSummary).getContent(), page.getTotalElements(),
                page.getNumber(), page.getSize());
    }

    @Transactional
    public AccountSummary updateStatus(long id, StatusUpdateRequest request) {
        User user = users.findById(id).orElseThrow(() -> new UserNotFoundException(id));
        UserStatus status = UserStatus.valueOf(request.status().toUpperCase());
        if (user.getId().equals(currentUserId()) && status == UserStatus.LOCKED) {
            throw new SelfLockException();
        }
        user.setStatus(status);
        users.save(user);
        if (status == UserStatus.LOCKED) {
            tokenService.revokeAllForUser(user.getId());
        }
        return toSummary(user);
    }

    private User requireCurrentUser() {
        return users.findById(currentUserId()).orElseThrow(() -> new UserNotFoundException(currentUserId()));
    }

    private Long currentUserId() {
        String principal = (String) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return Long.valueOf(principal);
    }

    private static AccountSummary toSummary(User user) {
        return new AccountSummary(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(), user.getDeliveryAddress(),
                user.getStatus().name(), user.getRole().name(), user.getCreatedAt());
    }

}
