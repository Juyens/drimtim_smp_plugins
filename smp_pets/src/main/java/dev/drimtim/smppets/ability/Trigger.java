package dev.drimtim.smppets.ability;

/** What can set off an ability. In the files they are written like {@code attack-mob}. */
public enum Trigger {
    /** Lasts for as long as the pet is out. */
    PASSIVE,
    /** Again and again, as often as the cooldown allows. */
    REPEATING,

    ATTACK_PLAYER,
    ATTACK_MOB,
    SHOOT_PLAYER,
    SHOOT_MOB,
    DEFEND_PLAYER,
    DEFEND_MOB,
    DEFEND_PROJECTILE,
    KILL_PLAYER,
    KILL_MOB,
    DEATH,

    FALL_DAMAGE,
    FIRE_DAMAGE,
    EXPLOSION_DAMAGE,
    DROWN_DAMAGE,
    /** Any damage that none of the other triggers covers. */
    OTHER_DAMAGE,

    MINE,
    EAT,
    FISH,
    JUMP,
    SNEAK,
    RIGHT_CLICK,
    SHOOT_BOW,
    ITEM_BREAK,

    /** When the pet appears. */
    SUMMON,
    /** A block broken by the owner is about to leave its drops. */
    BLOCK_DROPS,
    /** The owner steps on another block. */
    WALK,
    SWING,
    RIGHT_CLICK_ENTITY,
    HOLD_ITEM,
    BLOCK_WITH_SHIELD,
    ARROW_LAND,
    GLIDE,
    LIGHTNING_DAMAGE,
    PLAY_HORN,
    FISH_CAST,
    FISH_BITE,
    HOOK_ENTITY,
    COMMAND,
    TELEPORT;

    /** Whether the event behind it has damage that effects can change. */
    public boolean hasDamage() {
        return switch (this) {
            case ATTACK_PLAYER, ATTACK_MOB, SHOOT_PLAYER, SHOOT_MOB, DEFEND_PLAYER, DEFEND_MOB, DEFEND_PROJECTILE,
                    FALL_DAMAGE, FIRE_DAMAGE, EXPLOSION_DAMAGE, DROWN_DAMAGE, LIGHTNING_DAMAGE, OTHER_DAMAGE -> true;
            default -> false;
        };
    }

    /** Whether there is always someone else involved. */
    public boolean hasOther() {
        return switch (this) {
            case ATTACK_PLAYER, ATTACK_MOB, SHOOT_PLAYER, SHOOT_MOB, DEFEND_PLAYER, DEFEND_MOB,
                    KILL_PLAYER, KILL_MOB, RIGHT_CLICK_ENTITY, HOOK_ENTITY -> true;
            default -> false;
        };
    }

    /** Whether something is about to drop, so effects can change it. */
    public boolean hasDrops() {
        return this == BLOCK_DROPS || this == KILL_MOB;
    }

    /** Whether it happens before the action is done, in time to stop it. */
    public boolean isCancellable() {
        return hasDamage() || switch (this) {
            case EAT, FISH, FISH_CAST, FISH_BITE, HOOK_ENTITY, JUMP, SHOOT_BOW, RIGHT_CLICK_ENTITY, GLIDE, COMMAND,
                    HOLD_ITEM, MINE -> true;
            default -> false;
        };
    }
}
