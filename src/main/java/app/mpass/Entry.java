package app.mpass;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Collections;
import java.util.Objects;
import java.util.UUID;

public record Entry(UUID id, String name, String username, String password, Map<String, String> fields) {
    public Entry {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
        Objects.requireNonNull(username);
        Objects.requireNonNull(password);
        fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
        if (name.isBlank()) {
            throw new IllegalArgumentException("Entry name is required");
        }
    }

    @Override
    public String toString() {
        return name;
    }
}
