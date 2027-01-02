package dev.drimtim.smppets.model;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import kr.toxicity.model.api.bukkit.BetterModelBukkit;
import kr.toxicity.model.api.data.ModelAsset;
import kr.toxicity.model.api.data.renderer.ModelRenderer;
import kr.toxicity.model.api.event.ModelAssetsEvent;
import org.bukkit.plugin.Plugin;

/** The models that come inside this plugin, handed to BetterModel each time it loads. */
public final class BundledModels {

    /** Each one has a model called {@code smp_<pet>}. */
    public static final List<String> PETS = List.of(
            "dog", "tiger", "raccoon", "hippo", "giraffe", "turtle", "gorilla", "monkey", "dragon", "wyvern",
            "raptor", "demon", "robot", "octopus", "racecar", "bear", "reindeer", "mammoth");

    private static final String PREFIX = "smp_";

    private BundledModels() {
    }

    /** A file with the same name in BetterModel's folder goes first, to replace one of these. */
    public static void register(Plugin plugin) {
        List<ModelAsset> models = new ArrayList<>();
        for (String pet : PETS) {
            String name = PREFIX + pet;
            try (InputStream file = plugin.getResource("models/" + name + ".bbmodel")) {
                if (file == null) {
                    throw new IOException("Missing " + name);
                }
                models.add(ModelAsset.of(name, file.readAllBytes()));
            } catch (IOException e) {
                throw new IllegalStateException("The plugin jar is damaged", e);
            }
        }
        BetterModelBukkit.platform().eventBus().subscribe(plugin, ModelAssetsEvent.class, event -> {
            if (event.type() == ModelRenderer.Type.GENERAL) {
                models.stream()
                        .filter(model -> event.assets().stream().noneMatch(other -> other.name().equals(model.name())))
                        .forEach(event::addAsset);
            }
        });
    }
}
