package app.mpass;

import java.security.SecureRandom;

/** Generates entry passwords using a cryptographically secure random source. */
public final class PasswordGenerator {
    public static final int DEFAULT_LENGTH = 24;
    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 256;

    private static final String[] GROUPS = {
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
            "abcdefghijklmnopqrstuvwxyz",
            "0123456789",
            "!@#$%^&*()-_=+[]{}:,.?"
    };
    private static final String ALPHABET = String.join("", GROUPS);
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordGenerator() {}

    public static char[] generate(int length) {
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            throw new IllegalArgumentException("Password length must be between " + MIN_LENGTH + " and " + MAX_LENGTH);
        }
        char[] result = new char[length];
        for (int i = 0; i < GROUPS.length; i++) {
            String group = GROUPS[i];
            result[i] = group.charAt(RANDOM.nextInt(group.length()));
        }
        for (int i = GROUPS.length; i < length; i++) {
            result[i] = ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length()));
        }
        for (int i = result.length - 1; i > 0; i--) {
            int swap = RANDOM.nextInt(i + 1);
            char tmp = result[i];
            result[i] = result[swap];
            result[swap] = tmp;
        }
        return result;
    }
}
