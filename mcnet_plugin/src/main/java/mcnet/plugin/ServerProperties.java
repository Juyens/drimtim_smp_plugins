package mcnet.plugin;

import java.io.IOException;
import java.io.StringReader;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The host chooses the address and the ports in server.properties, and the network chooses the rest. */
final class ServerProperties {
    static final String FILE = "server.properties";

    private static final Set<String> HOST_KEYS = Set.of("server-ip", "server-port", "query.port", "rcon.port");
    private static final Pattern LINE = Pattern.compile("(?m)^([\\w.-]+)=.*$");

    private ServerProperties() {}

    static String merge(String network, String current) throws IOException {
        Properties host = parse(current);
        return LINE.matcher(network).replaceAll(line -> {
            String key = line.group(1);
            boolean keep = HOST_KEYS.contains(key) && host.containsKey(key);
            return Matcher.quoteReplacement(keep ? key + "=" + host.getProperty(key) : line.group());
        });
    }

    /** The server rewrites the comments and the order of the file, so only the values count. */
    static boolean sameValues(String first, String second) throws IOException {
        return parse(first).equals(parse(second));
    }

    private static Properties parse(String text) throws IOException {
        Properties properties = new Properties();
        properties.load(new StringReader(text));
        return properties;
    }
}
