package dev.drimtim.smppets.pet;

/**
 * How far a pet strays from its owner, in blocks.
 *
 * @param start it starts walking past this distance
 * @param hurry it speeds up past this distance
 * @param teleport it gives up walking past this distance
 */
public record Follow(double start, double hurry, double teleport) {

    /** What the pet does next. */
    public enum Action {
        STAY,
        WALK,
        HURRY,
        TELEPORT
    }

    public Action decide(boolean sitting, boolean mounted, double distance) {
        if (sitting || mounted || distance <= start) {
            return Action.STAY;
        }
        if (distance > teleport) {
            return Action.TELEPORT;
        }
        return distance > hurry ? Action.HURRY : Action.WALK;
    }
}
