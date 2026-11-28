package ca.tru.crave.user;

import ca.tru.crave.common.ApiException;
import java.util.regex.Pattern;

/** Shared credential validation rules. */
public final class PasswordRules {

    public static final String PASSWORD_MESSAGE =
            "Password must be at least 8 characters and include a letter and a number.";
    private static final Pattern PHONE = Pattern.compile("^\\+?1?[\\s.-]?\\(?\\d{3}\\)?[\\s.-]?\\d{3}[\\s.-]?\\d{4}$");
    private static final Pattern PIN = Pattern.compile("^\\d{4,6}$");

    private PasswordRules() {
    }

    public static void checkPassword(String field, String password) {
        if (password == null || password.length() < 8 || password.length() > 72
                || !password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*")) {
            throw ApiException.field(field, PASSWORD_MESSAGE);
        }
    }

    public static String normalizePhone(String field, String phone) {
        if (phone == null || !PHONE.matcher(phone.trim()).matches()) {
            throw ApiException.field(field, "Enter a valid phone number.");
        }
        String digits = phone.replaceAll("\\D", "");
        return digits.length() == 11 ? digits.substring(1) : digits;
    }

    public static void checkPin(String field, String pin) {
        if (pin == null || !PIN.matcher(pin).matches()) {
            throw ApiException.field(field, "PIN must be 4 to 6 digits.");
        }
    }
}
