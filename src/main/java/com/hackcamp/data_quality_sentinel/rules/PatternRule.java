package com.hackcamp.data_quality_sentinel.rules;

import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** This class will fail a row when a value doesn't match a format (e.g., "'bob@' is not a valid email"). */
public final class PatternRule extends ColumnRule {

    /** Ready-made formats. CUSTOM lets the user write their own regex, with safety limits. */
    public enum NamedPattern {
        EMAIL("email", null),
        UK_POSTCODE("UK postcode", "(?i)[A-Z]{1,2}[0-9][A-Z0-9]? ?[0-9][A-Z]{2}"),
        UK_PHONE("UK phone number", "(?:\\+44|0)[0-9]{9,10}"),
        DIGITS("number made of digits only", "[0-9]+"),
        LETTERS("text made of letters only", "[\\p{L} '-]+"),
        CUSTOM(null, null);

        private final String label;
        private final Pattern pattern;

        NamedPattern(String label, String regex) {
            this.label = label;
            this.pattern = regex == null ? null : Pattern.compile(regex);
        }

        public String getLabel() {
            return label;
        }

        public static NamedPattern fromValue(String value) {
            try {
                return NamedPattern.valueOf(value);
            } catch (IllegalArgumentException | NullPointerException exception) {
                throw new IllegalArgumentException(
                        "Choose a pattern: EMAIL, UK_POSTCODE, UK_PHONE, DIGITS, LETTERS or CUSTOM.");
            }
        }
    }

    public static final int MAX_REGEX_LENGTH = 200;
    private static final int MAX_VALUE_LENGTH = 1_000;
    private static final int MAX_REGEX_STEPS = 200_000;

    private static final Pattern EMAIL_LOCAL_PART = Pattern.compile(
            "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*");
    private static final Pattern DOMAIN_LABEL = Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?");
    private static final Pattern TOP_LEVEL_DOMAIN = Pattern.compile("[A-Za-z]{2,63}");

    private final NamedPattern namedPattern;
    private final Pattern customPattern;

    public PatternRule(String columnName, int columnIndex, NamedPattern namedPattern, String customRegex) {
        super(columnName, columnIndex);
        this.namedPattern = namedPattern;
        this.customPattern = namedPattern == NamedPattern.CUSTOM ? compileUserRegex(customRegex) : null;
    }

    /** Checks a user's regex before it is saved or used (length limit + must compile). */
    public static Pattern compileUserRegex(String regex) {
        if (regex == null || regex.isBlank()) {
            throw new IllegalArgumentException("Write a regular expression for a CUSTOM pattern.");
        }
        if (regex.length() > MAX_REGEX_LENGTH) {
            throw new IllegalArgumentException("The regular expression is too long (max " + MAX_REGEX_LENGTH + ").");
        }
        try {
            return Pattern.compile(regex);
        } catch (PatternSyntaxException exception) {
            throw new IllegalArgumentException("The regular expression is not valid.");
        }
    }

    public NamedPattern getNamedPattern() {
        return namedPattern;
    }

    @Override
    public String check(List<String> row) {
        String value = Values.clean(valueIn(row));
        if (value.isEmpty()) {
            return null;
        }
        if (namedPattern == NamedPattern.CUSTOM) {
            return checkCustom(value);
        }
        boolean ok = namedPattern == NamedPattern.EMAIL
                ? isValidEmail(value)
                : namedPattern.pattern.matcher(withoutPhoneSpacing(value)).matches();
        return ok ? null : "'" + Values.show(value) + "' is not a valid " + namedPattern.getLabel();
    }

    private String checkCustom(String value) {
        if (value.length() > MAX_VALUE_LENGTH) {
            return getColumnName() + " is too long to check against the pattern";
        }
        try {
            // A step limit stops a "evil" regex like (a+)+$ from freezing the server (ReDoS).
            boolean ok = customPattern.matcher(new LimitedText(value, MAX_REGEX_STEPS)).matches();
            return ok ? null : getColumnName() + " '" + Values.show(value) + "' does not match the required pattern";
        } catch (LimitedText.TooSlowException exception) {
            return getColumnName() + " '" + Values.show(value) + "' could not be checked (pattern too complex)";
        }
    }

    /** "07700 900-123" and "(0)7700900123" are fine for a phone; other patterns keep the text as it is. */
    private String withoutPhoneSpacing(String value) {
        return namedPattern == NamedPattern.UK_PHONE ? value.replaceAll("[\\s()-]", "") : value;
    }

    /** Shane's practical email check (not the full RFC), kept as it was. */
    private static boolean isValidEmail(String value) {
        if (value.length() > 254) {
            return false;
        }
        int at = value.indexOf('@');
        if (at <= 0 || at != value.lastIndexOf('@') || at > 64 || at == value.length() - 1) {
            return false;
        }
        String local = value.substring(0, at);
        String domain = value.substring(at + 1);
        if (domain.length() > 253 || !EMAIL_LOCAL_PART.matcher(local).matches()) {
            return false;
        }
        String[] labels = domain.split("\\.", -1);
        if (labels.length < 2 || !TOP_LEVEL_DOMAIN.matcher(labels[labels.length - 1]).matches()) {
            return false;
        }
        for (int i = 0; i < labels.length - 1; i++) {
            if (labels[i].length() > 63 || !DOMAIN_LABEL.matcher(labels[i]).matches()) {
                return false;
            }
        }
        return true;
    }

    /** This class will count every character the regex reads and stop it after too many steps. */
    static final class LimitedText implements CharSequence {

        static final class TooSlowException extends RuntimeException {
            TooSlowException() {
                super(null, null, false, false);
            }
        }

        private final String text;
        private final int[] steps;
        private final int maxSteps;

        LimitedText(String text, int maxSteps) {
            this(text, new int[1], maxSteps);
        }

        private LimitedText(String text, int[] steps, int maxSteps) {
            this.text = text;
            this.steps = steps;
            this.maxSteps = maxSteps;
        }

        @Override
        public char charAt(int index) {
            if (++steps[0] > maxSteps) {
                throw new TooSlowException();
            }
            return text.charAt(index);
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return new LimitedText(text.substring(start, end), steps, maxSteps);
        }

        @Override
        public String toString() {
            return text;
        }
    }
}
