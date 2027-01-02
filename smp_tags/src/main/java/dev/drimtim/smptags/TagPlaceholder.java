package dev.drimtim.smptags;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.jspecify.annotations.Nullable;

/**
 * {@code %smptags_image%}, the tag that someone wears, as it is in this moment. CustomNameplates
 * draws it over their head instead of its own image, which doesn't move.
 */
final class TagPlaceholder extends PlaceholderExpansion {

    private final Nameplates nameplates;
    private final Configuration configuration;
    private final String version;

    TagPlaceholder(Nameplates nameplates, Configuration configuration, String version) {
        this.nameplates = nameplates;
        this.configuration = configuration;
        this.version = version;
    }

    @Override
    public String getIdentifier() {
        return "smptags";
    }

    @Override
    public String getAuthor() {
        return "DrimTim";
    }

    @Override
    public String getVersion() {
        return version;
    }

    /** It comes with this plugin, so reloading PlaceholderAPI should not remove it. */
    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(@Nullable OfflinePlayer player, String parameters) {
        if (player == null || !parameters.equals("image")) {
            return null;
        }
        return nameplates.worn(player.getUniqueId(), configuration.animations(), Bukkit.getCurrentTick());
    }
}
