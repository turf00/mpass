package app.mpass;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

/** One encrypted file; no entry names, counts, or fields are stored outside the ciphertext. */
public final class Vault {
    private static final int MAGIC = 0x4d505331; // MPS1
    private static final int VERSION = 1;
    private static final int HEADER_SIZE = 4 * 5 + 16 + 12;
    private static final int MAX_FILE = 32 * 1024 * 1024;
    private static final int MAX_ENTRIES = 10_000;
    private static final int MAX_FIELDS = 1_000;
    private static final int MAX_STRING = 1024 * 1024;
    private static final int MEMORY_KIB = 65_536;
    private static final int ITERATIONS = 3;
    private static final int LANES = 1;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Path path;
    private byte[] key;
    private byte[] salt;
    private int memory;
    private int iterations;
    private int lanes;
    private List<Entry> entries;

    private Vault(Path path, byte[] key, byte[] salt, int memory, int iterations, int lanes, List<Entry> entries) {
        this.path = path;
        this.key = key;
        this.salt = salt;
        this.memory = memory;
        this.iterations = iterations;
        this.lanes = lanes;
        this.entries = List.copyOf(entries);
    }

    public static Vault create(Path path, char[] password) throws IOException, VaultException {
        checkNewPassword(password);
        if (Files.exists(path)) {
            throw new IOException("Vault already exists: " + path);
        }
        byte[] salt = random(16);
        byte[] key = derive(password, salt, MEMORY_KIB, ITERATIONS, LANES);
        Vault vault = new Vault(path, key, salt, MEMORY_KIB, ITERATIONS, LANES, List.of());
        try {
            vault.write(List.of(), key, salt, MEMORY_KIB, ITERATIONS, LANES);
            return vault;
        } catch (IOException | VaultException ex) {
            vault.lock();
            throw ex;
        }
    }

    public static Vault open(Path path, char[] password) throws IOException, VaultException {
        if (Files.size(path) > MAX_FILE) {
            throw new VaultException("Vault file exceeds size limit");
        }
        byte[] bytes = Files.readAllBytes(path);
        if (bytes.length < HEADER_SIZE + 16) {
            throw new VaultException("Invalid vault file");
        }
        ByteBuffer header = ByteBuffer.wrap(bytes, 0, HEADER_SIZE);
        if (header.getInt() != MAGIC || header.getInt() != VERSION) {
            throw new VaultException("Unsupported or invalid vault format");
        }
        int memory = header.getInt();
        int iterations = header.getInt();
        int lanes = header.getInt();
        // Bound untrusted KDF parameters before allocating memory.
        if (memory < 8192 || memory > 262144 || iterations < 1 || iterations > 10 || lanes < 1 || lanes > 4) {
            throw new VaultException("Invalid vault KDF parameters");
        }
        byte[] salt = new byte[16];
        byte[] nonce = new byte[12];
        header.get(salt);
        header.get(nonce);
        byte[] key = derive(password, salt, memory, iterations, lanes);
        boolean success = false;
        try {
            Cipher cipher = cipher(Cipher.DECRYPT_MODE, key, nonce, bytes, 0, HEADER_SIZE);
            byte[] plain = cipher.doFinal(bytes, HEADER_SIZE, bytes.length - HEADER_SIZE);
            try {
                Vault vault = new Vault(path, key, salt, memory, iterations, lanes, decode(plain));
                success = true;
                return vault;
            } finally {
                Arrays.fill(plain, (byte) 0);
            }
        } catch (AEADBadTagException ex) {
            throw new VaultException("Incorrect master password or damaged vault", ex);
        } catch (GeneralSecurityException ex) {
            throw new VaultException("Cannot decrypt vault", ex);
        } finally {
            if (!success) Arrays.fill(key, (byte) 0);
        }
    }

    public synchronized List<Entry> entries() {
        requireUnlocked();
        return entries;
    }

    public synchronized void save(List<Entry> updated) throws IOException, VaultException {
        requireUnlocked();
        List<Entry> copy = List.copyOf(updated);
        write(copy, key, salt, memory, iterations, lanes);
        entries = copy;
    }

    public synchronized void changeMasterPassword(char[] newPassword) throws IOException, VaultException {
        requireUnlocked();
        checkNewPassword(newPassword);
        byte[] newSalt = random(16);
        byte[] newKey = derive(newPassword, newSalt, MEMORY_KIB, ITERATIONS, LANES);
        try {
            write(entries, newKey, newSalt, MEMORY_KIB, ITERATIONS, LANES);
            Arrays.fill(key, (byte) 0);
            key = newKey;
            salt = newSalt;
            memory = MEMORY_KIB;
            iterations = ITERATIONS;
            lanes = LANES;
        } catch (IOException | VaultException ex) {
            Arrays.fill(newKey, (byte) 0);
            throw ex;
        }
    }

    public synchronized boolean verifyPassword(char[] password) throws VaultException {
        requireUnlocked();
        byte[] candidate = derive(password, salt, memory, iterations, lanes);
        try {
            return java.security.MessageDigest.isEqual(candidate, key);
        } finally {
            Arrays.fill(candidate, (byte) 0);
        }
    }

    public synchronized void lock() {
        if (key != null) {
            Arrays.fill(key, (byte) 0);
            key = null;
        }
        entries = List.of();
    }

    private void requireUnlocked() {
        if (key == null) {
            throw new IllegalStateException("Vault is locked");
        }
    }

    private static void checkNewPassword(char[] password) throws VaultException {
        if (password.length < 12) {
            throw new VaultException("Master password must be at least 12 characters; use a long, unique passphrase");
        }
    }

    private void write(List<Entry> data, byte[] encryptionKey, byte[] fileSalt, int mem, int rounds, int parallel)
            throws IOException, VaultException {
        byte[] nonce = random(12);
        ByteBuffer header = ByteBuffer.allocate(HEADER_SIZE);
        header.putInt(MAGIC).putInt(VERSION).putInt(mem).putInt(rounds).putInt(parallel).put(fileSalt).put(nonce);
        byte[] plain = encode(data);
        byte[] ciphertext;
        try {
            ciphertext = cipher(Cipher.ENCRYPT_MODE, encryptionKey, nonce, header.array(), 0, HEADER_SIZE)
                    .doFinal(plain);
        } catch (GeneralSecurityException ex) {
            throw new VaultException("Cannot encrypt vault", ex);
        } finally {
            Arrays.fill(plain, (byte) 0);
        }
        if (HEADER_SIZE + ciphertext.length > MAX_FILE) {
            throw new VaultException("Vault exceeds size limit");
        }
        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        Path temp = Files.createTempFile(parent, ".mpass-", ".tmp");
        try {
            try {
                Files.setPosixFilePermissions(temp, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
            } catch (UnsupportedOperationException ignored) {
                // Non-POSIX filesystems use their normal access controls.
            }
            try (var channel = java.nio.channels.FileChannel.open(temp, java.nio.file.StandardOpenOption.WRITE)) {
                ByteBuffer output = ByteBuffer.allocate(header.array().length + ciphertext.length);
                output.put(header.array()).put(ciphertext).flip();
                while (output.hasRemaining()) channel.write(output);
                channel.force(true);
            }
            try {
                Files.move(temp, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static byte[] derive(char[] password, byte[] salt, int mem, int rounds, int parallel) throws VaultException {
        byte[] input = org.bouncycastle.crypto.PBEParametersGenerator.PKCS5PasswordToUTF8Bytes(password);
        try {
            Argon2Parameters params = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withVersion(Argon2Parameters.ARGON2_VERSION_13).withSalt(salt)
                    .withMemoryAsKB(mem).withIterations(rounds).withParallelism(parallel).build();
            Argon2BytesGenerator generator = new Argon2BytesGenerator();
            generator.init(params);
            byte[] result = new byte[32];
            generator.generateBytes(input, result);
            return result;
        } catch (RuntimeException ex) {
            throw new VaultException("Key derivation failed", ex);
        } finally {
            Arrays.fill(input, (byte) 0);
        }
    }

    private static Cipher cipher(int mode, byte[] key, byte[] nonce, byte[] header, int offset, int length)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(header, offset, length);
        return cipher;
    }

    private static byte[] random(int size) {
        byte[] bytes = new byte[size];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private static byte[] encode(List<Entry> entries) throws IOException, VaultException {
        if (entries.size() > MAX_ENTRIES) {
            throw new VaultException("Too many entries");
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        Set<UUID> ids = new HashSet<>();
        OutputStream limited = new OutputStream() {
            @Override public void write(int value) throws IOException {
                if (buffer.size() >= MAX_FILE - HEADER_SIZE - 16) throw new IOException("Vault exceeds size limit");
                buffer.write(value);
            }

            @Override public void write(byte[] bytes, int offset, int length) throws IOException {
                if (length > MAX_FILE - HEADER_SIZE - 16 - buffer.size()) {
                    throw new IOException("Vault exceeds size limit");
                }
                buffer.write(bytes, offset, length);
            }
        };
        try (DataOutputStream out = new DataOutputStream(limited)) {
            out.writeInt(entries.size());
            for (Entry entry : entries) {
                if (!ids.add(entry.id())) throw new VaultException("Duplicate entry ID");
                out.writeLong(entry.id().getMostSignificantBits());
                out.writeLong(entry.id().getLeastSignificantBits());
                writeString(out, entry.name());
                writeString(out, entry.username());
                writeString(out, entry.password());
                if (entry.fields().size() > MAX_FIELDS) {
                    throw new VaultException("Too many fields");
                }
                out.writeInt(entry.fields().size());
                for (var field : entry.fields().entrySet()) {
                    writeString(out, field.getKey());
                    writeString(out, field.getValue());
                }
            }
        }
        return buffer.toByteArray();
    }

    private static List<Entry> decode(byte[] plain) throws VaultException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(plain))) {
            int count = in.readInt();
            if (count < 0 || count > MAX_ENTRIES) throw new IOException("Invalid entry count");
            List<Entry> result = new ArrayList<>(count);
            Set<UUID> ids = new HashSet<>();
            for (int i = 0; i < count; i++) {
                UUID id = new UUID(in.readLong(), in.readLong());
                String name = readString(in);
                String username = readString(in);
                String password = readString(in);
                int fields = in.readInt();
                if (fields < 0 || fields > MAX_FIELDS) throw new IOException("Invalid field count");
                Map<String, String> values = new LinkedHashMap<>();
                for (int j = 0; j < fields; j++) {
                    String key = readString(in);
                    if (values.putIfAbsent(key, readString(in)) != null) throw new IOException("Duplicate field");
                }
                if (!ids.add(id)) throw new IOException("Duplicate entry ID");
                result.add(new Entry(id, name, username, password, values));
            }
            if (in.available() != 0) throw new IOException("Unexpected trailing data");
            return result;
        } catch (IOException | IllegalArgumentException ex) {
            throw new VaultException("Invalid vault contents", ex);
        }
    }

    private static void writeString(DataOutputStream out, String value) throws IOException, VaultException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_STRING) throw new VaultException("Field is too long");
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static String readString(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MAX_STRING || length > in.available()) throw new IOException("Invalid string length");
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            throw new IOException("Invalid UTF-8", ex);
        }
    }
}
