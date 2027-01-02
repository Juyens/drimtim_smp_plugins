package dev.drimtim.smppets.pet;

import java.util.List;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The name over a pet and, behind it, its frame. They are two entities because in a single one
 * both would be at the same distance and flicker.
 */
final class PetLabel {

    /** How much closer than the frame the name is, in blocks. */
    private static final float IN_FRONT = 0.01F;

    /** The frame goes this much lower than the text, in blocks. */
    private static final double BELOW_TEXT = 0.25;

    private final TextDisplay text;
    private final @Nullable TextDisplay frame;
    private final List<TextDisplay> parts;

    /** @param frame null for a name without a frame */
    PetLabel(TextDisplay text, @Nullable TextDisplay frame) {
        this.text = text;
        this.frame = frame;
        this.parts = Stream.of(frame, text).filter(part -> part != null).map(TextDisplay.class::cast).toList();
    }

    /** They ride the body, so clients move everything together without any lag. */
    void ride(Entity body) {
        parts.forEach(body::addPassenger);
    }

    void leave(Entity body) {
        parts.forEach(body::removePassenger);
    }

    /** @param height blocks over the head of the body */
    void place(double height) {
        float y = (float) (frame == null ? height : height + BELOW_TEXT);
        parts.forEach(part -> part.setTransformation(new Transformation(
                new Vector3f(0, y, part == text && frame != null ? IN_FRONT : 0),
                new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf())));
    }

    void show(Component name, @Nullable Component drawnFrame) {
        text.text(name);
        if (frame != null && drawnFrame != null) {
            frame.text(drawnFrame);
        }
    }

    void setViewRange(float range) {
        parts.stream().filter(part -> part.getViewRange() != range).forEach(part -> part.setViewRange(range));
    }

    void teleport(Location spot) {
        parts.forEach(part -> part.teleport(spot));
    }

    boolean isValid() {
        return parts.stream().allMatch(Entity::isValid);
    }

    void remove() {
        parts.forEach(Entity::remove);
    }
}
