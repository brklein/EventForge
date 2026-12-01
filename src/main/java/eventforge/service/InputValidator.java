package eventforge.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Turns text typed into a form into checked values, so every screen reports errors the same way (NFR-2).
 * Every method throws ValidationException naming the field and saying how to fix it.
 */
public final class InputValidator {
    /** Accepts 24-hour times with one or two hour digits, such as 9:00 or 14:30. */
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm");

    private InputValidator() { }       // static helpers only

    /** Returns the trimmed text, or throws if it is null or blank (UC-1 alt 3a). */
    public static String requireText(String field, String text) {
        if (text == null || text.isBlank()) {
            throw new ValidationException(field, label(field) + " is required.");
        }
        return text.trim();
    }

    /**
     * Parses a whole number greater than zero, such as an event or room capacity (UC-2 alt 4a, UC-3 step 4).
     * Rejects blank, zero, negative, decimal ("2.5") and non-numeric ("abc") input (Matrix #7).
     */
    public static int parsePositiveInt(String field, String text) {
        String value = requireText(field, text);
        int number;
        try {
            number = Integer.parseInt(value);
        } catch (NumberFormatException e) {   // decimals, letters and numbers too large for an int
            throw new ValidationException(field,
                    label(field) + " must be a whole number, such as 25. \"" + value + "\" is not.");
        }
        if (number <= 0) {
            throw new ValidationException(field, label(field) + " must be greater than zero.");
        }
        return number;
    }

    /** Parses a date typed as YYYY-MM-DD. */
    public static LocalDate parseDate(String field, String text) {
        String value = requireText(field, text);
        try {
            return LocalDate.parse(value);    // ISO format, YYYY-MM-DD; also rejects impossible dates like 2026-02-30
        } catch (DateTimeParseException e) {
            throw new ValidationException(field,
                    label(field) + " must be a date written as YYYY-MM-DD, such as 2026-10-10.");
        }
    }

    /** Parses a time typed as HH:MM (24-hour). */
    public static LocalTime parseTime(String field, String text) {
        String value = requireText(field, text);
        try {
            return LocalTime.parse(value, TIME_FORMAT);
        } catch (DateTimeParseException e) {
            throw new ValidationException(field,
                    label(field) + " must be a 24-hour time written as HH:MM, such as 14:30.");
        }
    }

    /** Returns the trimmed email, or throws if it is blank or has no '@' with text on both sides. */
    public static String requireEmail(String field, String text) {
        String value = requireText(field, text);
        int at = value.indexOf('@');
        boolean oneAt = at == value.lastIndexOf('@');
        if (at <= 0 || at == value.length() - 1 || !oneAt || value.contains(" ")) {
            throw new ValidationException(field, label(field) + " must be an email address, such as jane@example.com.");
        }
        return value;
    }

    /** Turns a field name like "maxCapacity" into a label like "Max capacity" for messages. */
    private static String label(String field) {
        if (field == null || field.isEmpty()) {
            return "This field";
        }
        String spaced = field.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase();
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }
}
