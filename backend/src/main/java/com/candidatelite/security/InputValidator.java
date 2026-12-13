package com.candidatelite.security;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.candidatelite.exception.ApiException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Collects field errors for one request and throws a single 400 listing all of them.
 * Each method returns the normalised value, or null when the field is invalid.
 * (ESAPI-based validation rules from security.xml are added in Slice 2.)
 */
public final class InputValidator {

    private static final Logger LOG = LoggerFactory.getLogger(InputValidator.class);

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9._-]{3,50}$");
    // Pragmatic address check; the real proof of an address is a confirmation email.
    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$");
    private static final Pattern ORG_NAME = Pattern.compile("^[\\p{L}\\p{N}][\\p{L}\\p{N} &.,'()_-]{1,99}$");
    private static final Pattern CONTROL_CHARS = Pattern.compile("\\p{Cntrl}");
    // Multi-line text (notes) may contain line breaks and tabs, but no other control characters.
    private static final Pattern CONTROL_CHARS_EXCEPT_LINES = Pattern.compile("[\\p{Cntrl}&&[^\\r\\n\\t]]");
    private static final Pattern PERSON_NAME = Pattern.compile("^[\\p{L}\\p{M}][\\p{L}\\p{M} .'-]{0,59}$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9][0-9 ()-]{5,19}$");
    private static final Pattern SKILL = Pattern.compile("^[\\p{L}\\p{N}][\\p{L}\\p{N} +#./-]{0,39}$");
    static final int MAX_SKILLS = 30;
    static final int MAX_IDS = 50;

    private final Map<String, String> errors = new LinkedHashMap<>();

    public String username(String field, String value) {
        String v = trimmed(field, value);
        if (v != null && !USERNAME.matcher(v).matches()) {
            return fail(field, "Use 3-50 letters, digits, '.', '_' or '-'");
        }
        return v;
    }

    public String email(String field, String value) {
        String v = trimmed(field, value);
        if (v != null && (v.length() > 254 || !EMAIL.matcher(v).matches())) {
            return fail(field, "Enter a valid email address");
        }
        return v == null ? null : v.toLowerCase(java.util.Locale.ROOT);
    }

    public String text(String field, String value, int min, int max) {
        String v = trimmed(field, value);
        if (v != null && (v.length() < min || v.length() > max || CONTROL_CHARS.matcher(v).find())) {
            return fail(field, "Must be " + min + "-" + max + " characters");
        }
        return v;
    }

    /** Optional single-line text: null/blank -> null. */
    public String optionalText(String field, String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return text(field, value, 1, max);
    }

    /** Optional multi-line text (line breaks allowed): null/blank -> null. */
    public String optionalMultilineText(String field, String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        if (v.length() > max || CONTROL_CHARS_EXCEPT_LINES.matcher(v).find()) {
            return fail(field, "Must be at most " + max + " characters");
        }
        return v;
    }

    public String personName(String field, String value) {
        String v = trimmed(field, value);
        if (v != null && !PERSON_NAME.matcher(v).matches()) {
            return fail(field, "Use 1-60 letters, spaces, or . ' -");
        }
        return v;
    }

    /** Optional phone number: digits, spaces, ( ) - and an optional leading +. */
    public String optionalPhone(String field, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim();
        if (!PHONE.matcher(v).matches()) {
            return fail(field, "Enter a valid phone number");
        }
        return v;
    }

    /** Required whole number in [min, max]. */
    public Integer intRange(String field, Integer value, int min, int max) {
        if (value == null) {
            return fail(field, "Required");
        }
        if (value < min || value > max) {
            return fail(field, "Must be between " + min + " and " + max);
        }
        return value;
    }

    /** Optional whole number in [min, max] given as text (query parameters). */
    public Integer optionalIntRange(String field, String value, int min, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return intRange(field, Integer.valueOf(value.trim()), min, max);
        } catch (NumberFormatException e) {
            LOG.debug("Field {} is not a whole number", field);
            return fail(field, "Must be a whole number");
        }
    }

    /** Skills: trimmed, lower-case, without duplicates, at most {@value #MAX_SKILLS} (D-109). */
    public List<String> skills(String field, List<String> values) {
        if (values == null) {
            return List.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (String raw : values) {
            String v = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
            if (v.isEmpty()) {
                continue;
            }
            if (!SKILL.matcher(v).matches()) {
                fail(field, "Each skill: 1-40 letters, digits, spaces or + # . / -");
                return List.of();
            }
            out.add(v);
        }
        if (out.size() > MAX_SKILLS) {
            fail(field, "At most " + MAX_SKILLS + " skills");
            return List.of();
        }
        return List.copyOf(out);
    }

    /** A single optional skill used as a search value. */
    public String optionalSkill(String field, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim().toLowerCase(Locale.ROOT);
        return SKILL.matcher(v).matches() ? v : fail(field, "Invalid skill");
    }

    /** List of ids, duplicates removed; null -> empty. */
    public Set<UUID> uuids(String field, List<String> values) {
        if (values == null) {
            return Set.of();
        }
        if (values.size() > MAX_IDS) {
            fail(field, "Too many values");
            return Set.of();
        }
        Set<UUID> out = new LinkedHashSet<>();
        for (String v : values) {
            try {
                out.add(UUID.fromString(v == null ? "" : v.trim()));
            } catch (IllegalArgumentException e) {
                LOG.debug("Field {} holds a value that is not an id", field);
                fail(field, "Must be valid ids");
                return Set.of();
            }
        }
        return Collections.unmodifiableSet(out);
    }

    /** Like {@link #uuids}, but at least one id is required. */
    public Set<UUID> requiredUuids(String field, List<String> values, String messageIfEmpty) {
        Set<UUID> ids = uuids(field, values);
        if (ids.isEmpty()) {
            fail(field, messageIfEmpty);
        }
        return ids;
    }

    public UUID optionalUuid(String field, String value) {
        return value == null || value.isBlank() ? null : uuid(field, value);
    }

    public <E extends Enum<E>> E optionalEnum(String field, String value, Class<E> type) {
        return value == null || value.isBlank() ? null : enumValue(field, value, type);
    }

    public String organizationName(String field, String value) {
        String v = trimmed(field, value);
        if (v != null && !ORG_NAME.matcher(v).matches()) {
            return fail(field, "Use 2-100 letters, digits, spaces or & . , ' ( ) _ -");
        }
        return v;
    }

    /** New password: 8+ characters, at most 72 bytes, not equal to the username. */
    public String newPassword(String field, String value, String username) {
        if (value == null || value.isEmpty()) {
            return fail(field, "Required");
        }
        if (value.length() < 8) {
            return fail(field, "Must be at least 8 characters");
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > PasswordHasher.MAX_PASSWORD_BYTES) {
            return fail(field, "Must be at most " + PasswordHasher.MAX_PASSWORD_BYTES + " bytes");
        }
        if (username != null && value.equalsIgnoreCase(username)) {
            return fail(field, "Must not be the same as the username");
        }
        return value;
    }

    /** Login password: only presence and an upper bound (no hints about the policy). */
    public String loginPassword(String field, String value) {
        if (value == null || value.isEmpty()) {
            return fail(field, "Required");
        }
        if (value.length() > 1000) {
            return fail(field, "Too long");
        }
        return value;
    }

    public UUID uuid(String field, String value) {
        String v = trimmed(field, value);
        if (v == null) {
            return null;
        }
        try {
            return UUID.fromString(v);
        } catch (IllegalArgumentException e) {
            LOG.debug("Field {} is not a valid id", field);
            fail(field, "Must be a valid id");
            return null;
        }
    }

    public <E extends Enum<E>> E enumValue(String field, String value, Class<E> type) {
        String v = trimmed(field, value);
        if (v == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, v.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            LOG.debug("Field {} is not one of {}", field, java.util.Arrays.toString(type.getEnumConstants()));
            fail(field, "Invalid value");
            return null;
        }
    }

    public void throwIfInvalid() {
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
    }

    private String trimmed(String field, String value) {
        if (value == null || value.isBlank()) {
            return fail(field, "Required");
        }
        return value.trim();
    }

    private <T> T fail(String field, String message) {
        errors.putIfAbsent(field, message);
        return null;
    }
}
