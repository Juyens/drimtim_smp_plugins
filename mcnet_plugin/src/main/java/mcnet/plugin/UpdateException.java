package mcnet.plugin;

import java.io.IOException;

/** An update that cannot go on, with a message for the person who runs the server. */
final class UpdateException extends IOException {
    private static final long serialVersionUID = 1L;

    UpdateException(String message) {
        super(message);
    }
}
