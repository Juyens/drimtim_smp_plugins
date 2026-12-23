package mcnet.plugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Fills in the placeholders of the network with the values of the .env file. */
final class Secrets {
    // Values go in as plain text, so the ones that would need quotes or escapes are rejected.
    private static final String SAFE_VALUE = "[\\w.+/=-]+";

    private final List<Network.Secret> declared;
    private final Map<String, String> values;

    Secrets(List<Network.Secret> declared, Map<String, String> values) {
        this.declared = declared;
        this.values = values;
    }

    static Map<String, String> readEnv(Path file) throws IOException {
        Map<String, String> values = new HashMap<>();
        if (!Files.exists(file)) {
            return values;
        }
        for (String rawLine : Files.readAllLines(file)) {
            String line = rawLine.strip();
            if (line.startsWith("export ")) {
                line = line.substring("export ".length()).strip();
            }
            int equals = line.indexOf('=');
            if (line.startsWith("#") || equals < 1) {
                continue;
            }
            values.put(line.substring(0, equals).strip(), unquote(line.substring(equals + 1).strip()));
        }
        return values;
    }

    private static String unquote(String value) {
        boolean quoted = value.length() >= 2
                && (value.startsWith("\"") && value.endsWith("\"") || value.startsWith("'") && value.endsWith("'"));
        return quoted ? value.substring(1, value.length() - 1) : value;
    }

    boolean hasSecrets(String file) {
        return declared.stream().anyMatch(secret -> secret.file().equals(file));
    }

    String fillIn(String file, String text) throws UpdateException {
        String result = text;
        for (Network.Secret secret : declared) {
            if (!secret.file().equals(file)) {
                continue;
            }
            String value = values.get(secret.env());
            if (value == null || value.isEmpty()) {
                throw new UpdateException("the .env file has no value for " + secret.env());
            }
            if (!value.matches(SAFE_VALUE)) {
                throw new UpdateException(secret.env() + " can only have letters, digits and . _ - + / =");
            }
            result = result.replace("${" + secret.env() + "}", value);
        }
        return result;
    }
}
