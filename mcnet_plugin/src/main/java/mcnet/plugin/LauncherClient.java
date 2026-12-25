package mcnet.plugin;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Sends commands to the mcnet-launcher that started this server. */
final class LauncherClient {
    // The launcher sets it with the path of its socket.
    private static final String PROPERTY = "mcnet.launcher.socket";

    private LauncherClient() {}

    /** Whether the launcher started this server, and then it is the one that updates it. */
    static boolean isPresent() {
        return System.getProperty(PROPERTY) != null;
    }

    /** Gives {@code output} each line of the answer, until the launcher has no more to say. */
    static void send(String command, Consumer<String> output) throws IOException {
        Path socket = Path.of(System.getProperty(PROPERTY));
        try (SocketChannel channel = SocketChannel.open(UnixDomainSocketAddress.of(socket));
                PrintWriter out = new PrintWriter(Channels.newWriter(channel, StandardCharsets.UTF_8), true);
                BufferedReader in = new BufferedReader(Channels.newReader(channel, StandardCharsets.UTF_8))) {
            out.println(command);
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                output.accept(line);
            }
        }
    }
}
