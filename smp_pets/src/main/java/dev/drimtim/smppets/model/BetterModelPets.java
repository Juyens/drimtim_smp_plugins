package dev.drimtim.smppets.model;

import java.util.Locale;
import java.util.function.Consumer;
import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.animation.AnimationModifier;
import kr.toxicity.model.api.bone.BoneTags;
import kr.toxicity.model.api.bone.RenderedBone;
import kr.toxicity.model.api.bukkit.platform.BukkitAdapter;
import kr.toxicity.model.api.data.blueprint.ModelBoundingBox;
import kr.toxicity.model.api.data.renderer.ModelRenderer;
import kr.toxicity.model.api.data.renderer.RendererGroup;
import kr.toxicity.model.api.event.hitbox.HitBoxDamagedEvent;
import kr.toxicity.model.api.event.hitbox.HitBoxInteractAtEvent;
import kr.toxicity.model.api.mount.MountControllers;
import kr.toxicity.model.api.nms.HitBox;
import kr.toxicity.model.api.nms.ModelInteractionHand;
import kr.toxicity.model.api.texture.TextureIdentifier;
import kr.toxicity.model.api.tracker.EntityTracker;
import kr.toxicity.model.api.tracker.ModelScaler;
import kr.toxicity.model.api.tracker.TrackerModifier;
import kr.toxicity.model.api.tracker.TrackerUpdateAction;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/**
 * Models drawn by BetterModel, which plays {@code idle}, {@code walk} and {@code spawn} on
 * its own when a model has them.
 */
public final class BetterModelPets implements PetModels {

    @Override
    public @Nullable PetModel attach(LivingEntity body, Look look, Consumer<Player> onClick) {
        ModelRenderer renderer = find(look.model());
        if (renderer == null) {
            return null;
        }
        // BetterModel 3.9.0 only moves the models that each player is looking at, and after they
        // rejoin it goes by where they were when they left. Pets would stay invisible.
        EntityTracker tracker = renderer.create(
                BukkitAdapter.adapt(body),
                TrackerModifier.builder().damageTint(false).sightTrace(false).build(),
                created -> {
                    created.scaler(ModelScaler.value((float) look.scale()));
                    if (look.texture() != null) {
                        created.update(TrackerUpdateAction.texture(TextureIdentifier.of(look.texture())));
                    }
                });
        tracker.listenHitBox(HitBoxInteractAtEvent.class, event -> {
            event.setCancelled(true);
            Player player = Bukkit.getPlayer(event.getWho().uuid());
            if (player != null && event.getHand() == ModelInteractionHand.RIGHT) {
                onClick.accept(player);
            }
        });
        tracker.listenHitBox(HitBoxDamagedEvent.class, event -> event.setCancelled(true));
        return new Model(tracker, top(renderer) * look.scale());
    }

    /**
     * How high the highest part reaches, in blocks. {@link EntityTracker#height()} is of no use
     * here: it is where the head starts.
     */
    private static double top(ModelRenderer renderer) {
        double top = 0;
        for (RendererGroup bone : renderer.flatten().toList()) {
            ModelBoundingBox box = bone.getHitBox();
            if (box != null) {
                top = Math.max(top, bone.getPosition().y() + box.maxY());
            }
        }
        return top == 0 ? 1 : top;
    }

    /** BetterModel lowercases file names, so either spelling works in the pet files. */
    private static @Nullable ModelRenderer find(String name) {
        ModelRenderer exact = BetterModel.modelOrNull(name);
        return exact != null ? exact : BetterModel.modelOrNull(name.toLowerCase(Locale.ROOT));
    }

    private record Model(EntityTracker tracker, double height) implements PetModel {

        @Override
        public boolean isOpen() {
            return !tracker.isClosed();
        }

        @Override
        public void animate(String animation) {
            tracker.animate(animation, AnimationModifier.DEFAULT_WITH_PLAY_ONCE);
        }

        @Override
        public boolean mount(Player player, MountMode mode) {
            HitBox seat = seat();
            if (seat == null || mode == MountMode.NONE || seat.hasMountDriver()) {
                return false;
            }
            // Models made for pets rarely have a seat, and riding works on any hitbox.
            seat.mountController(mode == MountMode.FLY ? MountControllers.FLY : MountControllers.WALK);
            seat.mount(BukkitAdapter.adapt(player));
            return isMountedBy(player);
        }

        @Override
        public void dismount(Player player) {
            HitBox seat = seat();
            if (seat != null) {
                seat.dismount(BukkitAdapter.adapt(player));
            }
        }

        @Override
        public boolean isMountedBy(Player player) {
            // BetterModel's own list of riders forgets to remove whoever gets off by sneaking.
            HitBox seat = player.isInsideVehicle() ? seat() : null;
            return seat != null && seat.hasMountDriver();
        }

        @Override
        public boolean isPart(Entity entity) {
            // Each hitbox is an entity that carries another one, and players can aim at both.
            Entity carrier = entity.getVehicle();
            return tracker.registry().hitBoxes().stream().anyMatch(box -> box.uuid().equals(entity.getUniqueId())
                    || carrier != null && box.uuid().equals(carrier.getUniqueId()));
        }

        @Override
        public void close() {
            tracker.close();
        }

        private @Nullable HitBox seat() {
            RenderedBone bone = tracker.bone(candidate -> candidate.name().tagged(BoneTags.SEAT));
            if (bone == null || bone.getHitBox() == null) {
                bone = tracker.bone(candidate -> candidate.getHitBox() != null);
            }
            return bone == null ? null : bone.getHitBox();
        }
    }
}
