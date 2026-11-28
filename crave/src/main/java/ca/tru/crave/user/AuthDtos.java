package ca.tru.crave.user;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request/response shapes for authentication and profile endpoints. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank(message = "First name is required.") @Size(max = 60, message = "First name is too long.") String firstName,
            @NotBlank(message = "Last name is required.") @Size(max = 60, message = "Last name is too long.") String lastName,
            @NotBlank(message = "Email address must be entered.")
            @Email(message = "Please enter a valid email address.") @Size(max = 160) String email,
            @NotBlank(message = "Enter a valid phone number.") String phone,
            @NotBlank(message = "Password is required.") String password,
            @NotBlank(message = "Please confirm your password.") String confirmPassword,
            @AssertTrue(message = "Please accept the Terms & Privacy Policy.") boolean agreeTerms) {
    }

    public record LoginRequest(
            @NotBlank(message = "Email address must be entered.") String email,
            @NotBlank(message = "Password is required.") String password) {
    }

    public record OtpRequest(
            @NotBlank String challengeId,
            @NotBlank(message = "Enter the 6-digit verification code.") String code) {
    }

    public record Me(Long id, String fullName, String firstName, String email, String phone,
                     Role role, String defaultAddress) {
        public static Me from(User u) {
            return new Me(u.getId(), u.getFullName(), u.firstName(), u.getEmail(), u.getPhone(),
                    u.getRole(), u.getDefaultAddress());
        }
    }

    /** Either a signed-in user, or a pending manager verification step. */
    public record LoginResponse(String status, Me user, String challengeId, Integer expiresInSeconds,
                                String demoCode, String message) {
        public static LoginResponse signedIn(User u, String message) {
            return new LoginResponse("SIGNED_IN", Me.from(u), null, null, null, message);
        }

        public static LoginResponse otp(String challengeId, String demoCode) {
            return new LoginResponse("OTP_REQUIRED", null, challengeId, OtpChallenge.VALID_SECONDS, demoCode,
                    "A 6-digit verification code was sent to your manager email.");
        }
    }

    public record ProfileUpdate(
            @NotBlank(message = "Full name is required.") @Size(max = 120) String fullName,
            String phone,
            @Size(max = 250, message = "Address must be 250 characters or fewer.") String defaultAddress) {
    }

    public record PasswordChange(
            @NotBlank(message = "Enter your current password.") String currentPassword,
            @NotBlank(message = "Enter a new password.") String newPassword,
            @NotBlank(message = "Please confirm your new password.") String confirmPassword) {
    }
}
