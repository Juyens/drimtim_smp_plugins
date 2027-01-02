package dev.drimtim.smppets.item;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Yaml;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.profile.PlayerTextures;
import org.jspecify.annotations.Nullable;

/** How an item looks: a plain material, a resource pack model or a head with a skin. */
public record ItemSpec(Material material, @Nullable NamespacedKey model, @Nullable URL texture, boolean glint) {

    public static ItemSpec from(ConfigurationSection section) throws ConfigException {
        String name = Yaml.string(section, "material");
        Material material = Material.matchMaterial(name);
        if (material == null || !material.isItem() || material.isAir()) {
            throw new ConfigException(Yaml.path(section, "material") + ": \"" + name + "\" is not an item");
        }
        String model = Yaml.optional(section, "item-model");
        String texture = Yaml.optional(section, "texture");
        URL url = null;
        if (texture != null) {
            if (material != Material.PLAYER_HEAD) {
                throw new ConfigException(Yaml.path(section, "texture") + " only works with material: player_head");
            }
            url = HeadTexture.parse(texture).orElseThrow(() -> new ConfigException(
                    Yaml.path(section, "texture") + " must be a base64 value, a texture address or its hash"));
        }
        return new ItemSpec(
                material,
                model == null ? null : Yaml.key(model, Yaml.path(section, "item-model")),
                url,
                section.getBoolean("glint"));
    }

    public static ItemSpec of(Material material) {
        return new ItemSpec(material, null, null, false);
    }

    public ItemStack create(Component name, List<Component> lore) {
        ItemStack item = ItemStack.of(material);
        item.editMeta(meta -> {
            meta.displayName(upright(name));
            meta.lore(lore.stream().map(ItemSpec::upright).toList());
            if (model != null) {
                meta.setItemModel(model);
            }
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
        });
        if (texture != null) {
            item.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(profile(texture)));
        }
        return item;
    }

    /** Heads with the same texture get the same profile, otherwise they would not stack. */
    private static PlayerProfile profile(URL texture) {
        UUID id = UUID.nameUUIDFromBytes(texture.toString().getBytes(StandardCharsets.UTF_8));
        PlayerProfile profile = Bukkit.createProfile(id);
        PlayerTextures textures = profile.getTextures();
        textures.setSkin(texture);
        profile.setTextures(textures);
        return profile;
    }

    /** Minecraft shows custom names and lore in italics unless told otherwise. */
    private static Component upright(Component text) {
        return text.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
