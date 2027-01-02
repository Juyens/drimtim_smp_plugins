package dev.drimtim.smptags;

/** A mistake in a configuration file, described for whoever edits it. */
final class ConfigException extends Exception {

    private static final long serialVersionUID = 1L;

    ConfigException(String message) {
        super(message);
    }
}
