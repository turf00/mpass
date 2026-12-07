package app.mpass;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class PasswordGeneratorTest {
    @Test void generatesRequestedLengthAndAllCharacterGroups() {
        for (int length : new int[] {8, 12, PasswordGenerator.DEFAULT_LENGTH, PasswordGenerator.MAX_LENGTH}) {
            char[] password = PasswordGenerator.generate(length);
            assertEquals(length, password.length);
            String result = new String(password);
            assertTrue(result.matches(".*[A-Z].*"));
            assertTrue(result.matches(".*[a-z].*"));
            assertTrue(result.matches(".*[0-9].*"));
            assertTrue(result.matches(".*[!@#$%^&*()_+=\\[\\]{}:,?.-].*"));
            Arrays.fill(password, '\0');
        }
    }

    @Test void rejectsUnusableLengthsAndGeneratesDifferentPasswords() {
        assertThrows(IllegalArgumentException.class, () -> PasswordGenerator.generate(0));
        assertThrows(IllegalArgumentException.class, () -> PasswordGenerator.generate(7));
        assertThrows(IllegalArgumentException.class, () -> PasswordGenerator.generate(257));
        char[] first = PasswordGenerator.generate(24);
        char[] second = PasswordGenerator.generate(24);
        assertFalse(Arrays.equals(first, second));
        Arrays.fill(first, '\0');
        Arrays.fill(second, '\0');
    }
}
