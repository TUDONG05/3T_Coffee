package threet.coffee.identity.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.identity.dto.AuthDtos.UserInfo;
import threet.coffee.identity.dto.UserDtos.AccountSummary;
import threet.coffee.identity.dto.UserDtos.PageResponse;
import threet.coffee.identity.dto.UserDtos.RoleUpdateRequest;
import threet.coffee.identity.dto.UserDtos.StatusUpdateRequest;
import threet.coffee.identity.dto.UserDtos.UpdateProfileRequest;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.entity.UserAvatar;
import threet.coffee.identity.entity.UserRole;
import threet.coffee.identity.entity.UserStatus;
import threet.coffee.identity.exception.SelfLockException;
import threet.coffee.identity.exception.UserNotFoundException;
import threet.coffee.identity.exception.WrongCurrentPasswordException;
import threet.coffee.identity.repository.UserAvatarRepository;
import threet.coffee.identity.repository.UserRepository;

@Service
public class AccountService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    private final UserAvatarRepository avatars;

    public AccountService(UserRepository users, PasswordEncoder passwordEncoder, TokenService tokenService,
                          UserAvatarRepository avatars) {
        this.avatars = avatars;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    @Transactional(readOnly = true)
    public UserInfo currentUser() {
        User user = requireCurrentUser();
        return UserInfo.of(user);
    }

    @Transactional
    public UserInfo updateProfile(UpdateProfileRequest request) {
        User user = requireCurrentUser();
        user.setFullName(request.fullName().trim());
        // Empty or omitted optional fields preserve the saved contact information.
        if (request.phone() != null) user.setPhone(request.phone());
        if (request.deliveryAddress() != null) user.setDeliveryAddress(request.deliveryAddress());
        users.save(user);
        return UserInfo.of(user);
    }

    @Transactional
    public UserInfo updateAvatar(byte[] bytes) {
        String contentType = AvatarImage.detect(bytes);
        User user = requireCurrentUser();
        avatars.save(new UserAvatar(user.getId(), contentType, bytes));
        user.setAvatarUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
        users.save(user);
        return UserInfo.of(user);
    }

    @Transactional
    public UserInfo removeAvatar() {
        User user = requireCurrentUser();
        avatars.deleteById(user.getId());
        user.setAvatarUpdatedAt(null);
        users.save(user);
        return UserInfo.of(user);
    }

    @Transactional(readOnly = true)
    public Optional<UserAvatar> currentAvatar() {
        return avatars.findById(requireCurrentUser().getId());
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
    public PageResponse listAccounts(String query, String role, String status, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        UserRole roleFilter = role == null || role.isBlank() ? null : UserRole.valueOf(role.trim().toUpperCase());
        UserStatus statusFilter = status == null || status.isBlank() ? null : UserStatus.valueOf(status.trim().toUpperCase());
        String like = query == null || query.isBlank() ? null : "%" + query.trim().toLowerCase() + "%";
        Specification<User> spec = (root, cq, cb) -> {
            List<jakarta.persistence.criteria.Predicate> filters = new java.util.ArrayList<>();
            if (like != null) {
                filters.add(cb.or(cb.like(cb.lower(root.get("email")), like), cb.like(cb.lower(root.get("fullName")), like)));
            }
            if (roleFilter != null) filters.add(cb.equal(root.get("role"), roleFilter));
            if (statusFilter != null) filters.add(cb.equal(root.get("status"), statusFilter));
            return cb.and(filters.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        return toPageResponse(users.findAll(spec, pageRequest));
    }

    private static PageResponse toPageResponse(Page<User> page) {
        return new PageResponse(page.map(AccountService::toSummary).getContent(), page.getTotalElements(),
                page.getNumber(), page.getSize());
    }

    @Transactional
    public AccountSummary updateStatus(long id, StatusUpdateRequest request) {
        User user = lockAccountForAdminUpdate(id);
        UserStatus status = UserStatus.valueOf(request.status().toUpperCase());
        if (user.getId().equals(currentUserId()) && status == UserStatus.LOCKED) {
            throw new SelfLockException();
        }
        if (user.getStatus() == status) return toSummary(user);
        user.setStatus(status);
        if (status == UserStatus.LOCKED) {
            user.invalidateAccess();
            tokenService.revokeAllForUser(user.getId());
        }
        users.save(user);
        return toSummary(user);
    }

    @Transactional
    public AccountSummary updateRole(long id, RoleUpdateRequest request) {
        User user = lockAccountForAdminUpdate(id);
        UserRole role = UserRole.valueOf(request.role());
        if (user.getRole() == role) return toSummary(user);
        if (user.getId().equals(currentUserId())) {
            throw new IllegalArgumentException("Cannot change your own role");
        }
        user.setRole(role);
        user.invalidateAccess();
        users.save(user);
        tokenService.revokeAllForUser(user.getId());
        return toSummary(user);
    }

    private User lockAccountForAdminUpdate(long id) {
        Long adminId = currentUserId();
        // Lock both accounts in ID order so simultaneous changes cannot remove both administrators.
        List<User> accounts = users.findAccountsForUpdate(List.of(adminId, id));
        boolean activeAdmin = accounts.stream().anyMatch(user -> user.getId().equals(adminId)
                && user.getRole() == UserRole.ADMIN && user.getStatus() == UserStatus.ACTIVE);
        if (!activeAdmin) throw new AccessDeniedException("Administrator access required");
        return accounts.stream().filter(user -> user.getId().equals(id)).findFirst()
                .orElseThrow(() -> new UserNotFoundException(id));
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
