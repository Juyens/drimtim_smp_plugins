package mcnet.plugin;

/**
 * What to update from.
 *
 * @param repo   GitHub repository, as owner/name
 * @param ref    branch, tag or commit
 * @param server server of the network that runs here
 */
record Settings(String repo, String ref, String server) {
    boolean isConfigured() {
        return !repo.isBlank() && !server.isBlank();
    }

    void validate() throws UpdateException {
        if (!repo.matches("[\\w.-]+/[\\w.-]+")) {
            throw new UpdateException("repo must look like owner/name");
        }
        if (!ref.matches("\\w[\\w./-]*") || ref.contains("..")) {
            throw new UpdateException("ref is not a valid branch, tag or commit");
        }
        if (!server.matches("\\w[\\w.-]*")) {
            throw new UpdateException("server is not a valid server name");
        }
    }
}
