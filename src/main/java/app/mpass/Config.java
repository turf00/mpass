package app.mpass;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public record Config(Path vaultPath, int clipboardSeconds, int inactivitySeconds, double uiScale) {
    public static Config load(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new IOException("Missing config.properties: copy config.properties.example to " + file.toAbsolutePath());
        }
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        }
        String name = properties.getProperty("vault.path", "passwords.vault").trim();
        if (name.isEmpty()) {
            throw new IOException("vault.path must not be empty");
        }
        Path parent = file.toAbsolutePath().getParent();
        Path vault = parent.resolve(name).normalize();
        return new Config(vault, seconds(properties, "clipboard.clear.seconds", 30),
                seconds(properties, "lock.inactivity.seconds", 300), scale(properties));
    }

    private static int seconds(Properties properties, String key, int defaultValue) throws IOException {
        try {
            int value = Integer.parseInt(properties.getProperty(key, Integer.toString(defaultValue)).trim());
            if (value < 1 || value > 86400) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new IOException(key + " must be an integer between 1 and 86400", ex);
        }
    }

    private static double scale(Properties properties) throws IOException {
        try {
            double value = Double.parseDouble(properties.getProperty("ui.scale", "1.5").trim());
            if (!Double.isFinite(value) || value < 0.75 || value > 3.0) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new IOException("ui.scale must be a number between 0.75 and 3.0", ex);
        }
    }
}
