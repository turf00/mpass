package app.mpass;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigTest {
    @TempDir Path dir;

    @Test void readsRealPropertiesFileAndDefaults() throws Exception {
        Path file = dir.resolve("config.properties");
        Files.writeString(file, "vault.path=other.vault\nclipboard.clear.seconds=4\nlock.inactivity.seconds=60\nui.scale=2.0\n");
        assertEquals(new Config(dir.resolve("other.vault"), 4, 60, 2.0), Config.load(file));
        Files.writeString(file, "");
        assertEquals(new Config(dir.resolve("passwords.vault"), 30, 300, 1.5), Config.load(file));
    }

    @Test void rejectsMissingOrInvalidFile() throws Exception {
        Path file = dir.resolve("config.properties");
        assertThrows(IOException.class, () -> Config.load(file));
        Files.writeString(file, "clipboard.clear.seconds=0\n");
        assertThrows(IOException.class, () -> Config.load(file));
        Files.writeString(file, "lock.inactivity.seconds=oops\n");
        assertThrows(IOException.class, () -> Config.load(file));
        Files.writeString(file, "vault.path=  \n");
        assertThrows(IOException.class, () -> Config.load(file));
        Files.writeString(file, "ui.scale=NaN\n");
        assertThrows(IOException.class, () -> Config.load(file));
        Files.writeString(file, "ui.scale=4\n");
        assertThrows(IOException.class, () -> Config.load(file));
    }
}
