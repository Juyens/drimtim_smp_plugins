package dev.drimtim.smppack;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jspecify.annotations.Nullable;

/** Provides {@code %smppack_loaded%}: {@code yes} or {@code no}. */
final class PackExpansion extends PlaceholderExpansion {

    private final PackTracker tracker;
    private final String version;

    PackExpansion(PackTracker tracker, String version) {
        this.tracker = tracker;
        this.version = version;
    }

    @Override
    public String getIdentifier() {
        return "smppack";
    }

    @Override
    public String getAuthor() {
        return "Drimtim";
    }

    @Override
    public String getVersion() {
        return version;
    }

    /** Keeps the expansion registered after {@code /papi reload}. */
    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(@Nullable OfflinePlayer player, String params) {
        if (!params.equalsIgnoreCase("loaded")) {
            return null;
        }
        return player != null && tracker.hasPack(player.getUniqueId()) ? "yes" : "no";
    }
}
