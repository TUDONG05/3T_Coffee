package threet.coffee.identity.dto;

public final class UserDtos {

    public record UpdateProfileRequest(@jakarta.validation.constraints.NotBlank String fullName, String phone,
            @jakarta.validation.constraints.Size(max = 500, message = "Delivery address must not exceed 500 characters")
            String deliveryAddress) {
    }

    public record ChangePasswordRequest(
            @jakarta.validation.constraints.NotBlank String currentPassword,
            @jakarta.validation.constraints.Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                    message = "Password must be 8-64 characters with at least one letter and one digit")
            String newPassword) {
    }

    public record StatusUpdateRequest(@jakarta.validation.constraints.NotBlank String status) {
    }

    public record AccountSummary(long id, String email, String fullName, String phone, String deliveryAddress,
                                 String status, String role,
                                 java.time.LocalDateTime createdAt) {
    }

    public record PageResponse(java.util.List<AccountSummary> content, long totalElements, int page, int size) {
    }

    private UserDtos() {
    }
}
