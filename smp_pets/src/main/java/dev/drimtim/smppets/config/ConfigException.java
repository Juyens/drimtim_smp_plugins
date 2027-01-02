package dev.drimtim.smppets.config;

/** A mistake in a configuration file, described for whoever edits it. */
public final class ConfigException extends Exception {

    private static final long serialVersionUID = 1L;

    public ConfigException(String message) {
        super(message);
    }
}
