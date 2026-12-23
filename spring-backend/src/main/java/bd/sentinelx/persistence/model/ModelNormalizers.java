package bd.sentinelx.persistence.model;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.ChronoField;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Port of the shared identifier normalization helpers in backend/models.py.
 */
public final class ModelNormalizers {

    private static final DateTimeFormatter UTC_ISO_FORMATTER = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd'T'HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 6, true)
            .appendOffset("+HH:MM", "+00:00")
            .toFormatter(Locale.ROOT);

    private ModelNormalizers() {
    }

    public static String normalizeNid(String value) {
        return digitsOnly(value);
    }

    public static String normalizeEmail(String value) {
        return value == null ? "" : stripUnicodeWhitespace(value).toLowerCase(Locale.ROOT);
    }

    public static String normalizePhone(String value) {
        String phone = digitsOnly(value);
        if (phone.startsWith("00880")) {
            phone = phone.substring(2);
        }
        if (phone.startsWith("880")) {
            return "+" + phone;
        }
        if (phone.startsWith("01") && phone.length() == 11) {
            return "+880" + phone.substring(1);
        }
        if (phone.startsWith("1") && phone.length() == 10) {
            return "+880" + phone;
        }
        return phone.isEmpty() ? "" : "+" + phone;
    }

    public static String utcNowIso() {
        return UTC_ISO_FORMATTER.format(
                OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS));
    }

    private static String digitsOnly(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return value.codePoints()
                .filter(Character::isDigit)
                .mapToObj(Character::toString)
                .collect(Collectors.joining());
    }

    private static String stripUnicodeWhitespace(String value) {
        int start = 0;
        int end = value.length();
        while (start < end) {
            int codePoint = value.codePointAt(start);
            if (!Character.isWhitespace(codePoint) && !Character.isSpaceChar(codePoint)) {
                break;
            }
            start += Character.charCount(codePoint);
        }
        while (start < end) {
            int codePoint = value.codePointBefore(end);
            if (!Character.isWhitespace(codePoint) && !Character.isSpaceChar(codePoint)) {
                break;
            }
            end -= Character.charCount(codePoint);
        }
        return value.substring(start, end);
    }
}
