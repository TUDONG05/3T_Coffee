package threet.coffee.identity.dto;

public final class UserDtos {

    public record UpdateProfileRequest(
            @jakarta.validation.constraints.NotBlank(message = "Full name must not be blank")
            @jakarta.validation.constraints.Size(max = 150, message = "Full name must not exceed 150 characters")
            String fullName,
            @jakarta.validation.constraints.Size(max = 30, message = "Phone must not exceed 30 characters")
            @jakarta.validation.constraints.Pattern(
                    regexp = "^(?=(?:[^0-9]*[0-9]){9,15}[^0-9]*$)\\+?[0-9 ()-]+$",
                    message = "Phone must contain 9-15 digits and valid formatting")
            String phone,
            @jakarta.validation.constraints.Size(max = 500, message = "Delivery address must not exceed 500 characters")
            String deliveryAddress) {
        public UpdateProfileRequest {
            fullName = fullName == null ? null : fullName.trim();
            phone = optionalText(phone);
            deliveryAddress = optionalText(deliveryAddress);
        }
    }

    private static String optionalText(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    public record ChangePasswordRequest(
            @jakarta.validation.constraints.NotBlank String currentPassword,
            @jakarta.validation.constraints.Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                    message = "Password must be 8-64 characters with at least one letter and one digit")
            String newPassword) {
    }

    public record StatusUpdateRequest(@jakarta.validation.constraints.NotBlank String status) {
    }

    public record RoleUpdateRequest(
            @jakarta.validation.constraints.NotBlank
            @jakarta.validation.constraints.Pattern(regexp = "ADMIN|CUSTOMER", message = "Role must be ADMIN or CUSTOMER")
            String role) {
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
