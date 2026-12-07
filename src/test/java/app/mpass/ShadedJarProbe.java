package app.mpass;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Invoked by a separate JVM with only the shaded JAR and test classes on its classpath. */
public final class ShadedJarProbe {
    private ShadedJarProbe() {}

    public static void main(String[] args) throws Exception {
        Path file = Path.of(args[0]);
        char[] password = "standalone-probe-master".toCharArray();
        Vault vault = Vault.create(file, password);
        Entry entry = new Entry(UUID.randomUUID(), "probe", "username", "secret", Map.of("key", "value"));
        vault.save(List.of(entry));
        vault.lock();
        Vault opened = Vault.open(file, password);
        if (!opened.entries().equals(List.of(entry))) throw new AssertionError("Shaded JAR vault round-trip failed");
        opened.lock();
    }
}
