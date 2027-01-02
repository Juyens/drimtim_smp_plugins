package dev.drimtim.smppets.pet;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jspecify.annotations.Nullable;

/** Finds where a pet can stand next to its owner, also indoors and underground. */
final class SafeSpot {

    private static final int[] HEIGHTS = {0, 1, -1, 2, -2, -3};
    private static final double[] ANGLES = {180, 135, -135, 90, -90, 45, -45, 0};
    private static final double DISTANCE = 1.8;

    private SafeSpot() {
    }

    /** Tries behind the owner first. Returns null if there is no ground nearby. */
    static @Nullable Location near(Player owner) {
        Location center = owner.getLocation();
        center.setPitch(0);
        Vector ahead = center.getDirection().multiply(DISTANCE);
        for (double angle : ANGLES) {
            Location side = center.clone().add(ahead.clone().rotateAroundY(Math.toRadians(angle)));
            for (int height : HEIGHTS) {
                Block feet = side.clone().add(0, height, 0).getBlock();
                if (canStand(feet)) {
                    Location spot = feet.getLocation().add(0.5, 0, 0.5);
                    spot.setDirection(center.toVector().subtract(spot.toVector()).setY(0));
                    return spot;
                }
            }
        }
        return canStand(center.getBlock()) ? center : null;
    }

    private static boolean canStand(Block feet) {
        return isFree(feet) && isFree(feet.getRelative(0, 1, 0)) && feet.getRelative(0, -1, 0).isSolid();
    }

    private static boolean isFree(Block block) {
        return block.isPassable() && !block.isLiquid();
    }
}
