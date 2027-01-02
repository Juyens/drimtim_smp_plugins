package dev.drimtim.smppets.model;

import java.util.function.Consumer;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Where models come from. The rest of the plugin doesn't know which engine draws them. */
public interface PetModels {

    /**
     * Puts a model on an entity, hiding the entity itself.
     *
     * @param onClick receives whoever right-clicks the model
     * @return null if the model is not available, at least for now
     */
    @Nullable PetModel attach(LivingEntity body, Look look, Consumer<Player> onClick);
}
