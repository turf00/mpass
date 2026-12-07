package app.mpass;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VaultTest {
    @TempDir Path dir;

    @Test void roundTripAndEntryChanges() throws Exception {
        Path file = dir.resolve("test.vault");
        char[] password = "correct horse battery staple".toCharArray();
        Vault vault = Vault.create(file, password);
        Entry entry = new Entry(UUID.randomUUID(), "Site", "user", "pásswørd", Map.of("url", "https://example.org"));
        vault.save(List.of(entry));
        assertEquals(1, vault.entries().size());
        byte[] onDisk = Files.readAllBytes(file);
        assertFalse(new String(onDisk, java.nio.charset.StandardCharsets.ISO_8859_1).contains("Site"));
        vault.lock();
        assertThrows(IllegalStateException.class, vault::entries);
        Vault reopened = Vault.open(file, password);
        assertEquals(List.of(entry), reopened.entries());
        Entry changed = new Entry(entry.id(), "Site", "other", "new", Map.of());
        reopened.save(List.of(changed));
        assertEquals(List.of(changed), reopened.entries());
        reopened.save(List.of());
        reopened.lock();
        assertEquals(List.of(), Vault.open(file, password).entries());
        Arrays.fill(password, '\0');
    }

    @Test void wrongPasswordAndTamperingAreRejected() throws Exception {
        Path file = dir.resolve("test.vault");
        Vault.create(file, "correct-long-master".toCharArray()).lock();
        assertThrows(VaultException.class, () -> Vault.open(file, "wrong".toCharArray()));
        byte[] bytes = Files.readAllBytes(file);
        bytes[25] ^= 1; // authenticated salt
        Files.write(file, bytes);
        assertThrows(VaultException.class, () -> Vault.open(file, "correct-long-master".toCharArray()));
        bytes[25] ^= 1;
        bytes[bytes.length - 1] ^= 1;
        Files.write(file, bytes);
        assertThrows(VaultException.class, () -> Vault.open(file, "correct-long-master".toCharArray()));
        Files.write(file, new byte[] {1, 2, 3});
        assertThrows(VaultException.class, () -> Vault.open(file, "correct-long-master".toCharArray()));
    }

    @Test void oversizedKdfSettingsAndFilesAreRejectedBeforeDerivation() throws Exception {
        Path file = dir.resolve("test.vault");
        Vault.create(file, "correct-long-master".toCharArray()).lock();
        byte[] bytes = Files.readAllBytes(file);
        java.nio.ByteBuffer.wrap(bytes).putInt(8, Integer.MAX_VALUE);
        Files.write(file, bytes);
        assertThrows(VaultException.class, () -> Vault.open(file, "correct-long-master".toCharArray()));
        Files.write(file, new byte[32 * 1024 * 1024 + 1]);
        assertThrows(VaultException.class, () -> Vault.open(file, "correct-long-master".toCharArray()));
    }

    @Test void failedSaveKeepsPreviousFileAndEntries() throws Exception {
        Path file = dir.resolve("test.vault");
        Vault vault = Vault.create(file, "correct-long-master".toCharArray());
        Entry valid = new Entry(UUID.randomUUID(), "Good", "", "secret", Map.of());
        vault.save(List.of(valid));
        byte[] before = Files.readAllBytes(file);
        Entry tooLong = new Entry(UUID.randomUUID(), "Too long", "", "x".repeat(1024 * 1024 + 1), Map.of());
        assertThrows(VaultException.class, () -> vault.save(List.of(valid, tooLong)));
        assertArrayEquals(before, Files.readAllBytes(file));
        assertEquals(List.of(valid), vault.entries());
        vault.lock();
        assertEquals(List.of(valid), Vault.open(file, "correct-long-master".toCharArray()).entries());
    }

    @Test void masterChangeRequiresNewPasswordAndPreservesEntries() throws Exception {
        Path file = dir.resolve("test.vault");
        Vault vault = Vault.create(file, "original-long-pass".toCharArray());
        Entry entry = new Entry(UUID.randomUUID(), "Site", "name", "pass", Map.of());
        vault.save(List.of(entry));
        assertTrue(vault.verifyPassword("original-long-pass".toCharArray()));
        assertFalse(vault.verifyPassword("wrong".toCharArray()));
        assertThrows(VaultException.class, () -> vault.changeMasterPassword("short".toCharArray()));
        vault.changeMasterPassword("replacement-long-pass".toCharArray());
        vault.lock();
        assertThrows(VaultException.class, () -> Vault.open(file, "original-long-pass".toCharArray()));
        assertEquals(List.of(entry), Vault.open(file, "replacement-long-pass".toCharArray()).entries());
    }

    @Test void duplicateIdsAndOversizedCountsCannotBeSaved() throws Exception {
        Vault vault = Vault.create(dir.resolve("test.vault"), "correct-long-master".toCharArray());
        Entry item = new Entry(UUID.randomUUID(), "a", "", "", Map.of());
        List<Entry> items = new ArrayList<>(java.util.Collections.nCopies(10_001, item));
        assertThrows(VaultException.class, () -> vault.save(items));
        assertThrows(VaultException.class, () -> vault.save(List.of(item, item)));
        vault.lock();
    }

    @Test void cannotCreateOverExistingFileOrUseEmptyPassword() throws Exception {
        Path file = dir.resolve("test.vault");
        assertThrows(VaultException.class, () -> Vault.create(file, new char[0]));
        assertThrows(VaultException.class, () -> Vault.create(file, "short".toCharArray()));
        Vault.create(file, "correct-long-master".toCharArray()).lock();
        assertThrows(IOException.class, () -> Vault.create(file, "correct-long-master".toCharArray()));
    }
}
