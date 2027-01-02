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
    ITEM_BREAK;

    /** Whether the event behind it has damage that effects can change. */
    public boolean hasDamage() {
        return switch (this) {
            case ATTACK_PLAYER, ATTACK_MOB, SHOOT_PLAYER, SHOOT_MOB, DEFEND_PLAYER, DEFEND_MOB, DEFEND_PROJECTILE,
                    FALL_DAMAGE, FIRE_DAMAGE, EXPLOSION_DAMAGE, DROWN_DAMAGE, OTHER_DAMAGE -> true;
            default -> false;
        };
    }

    /** Whether there is always someone else involved. */
    public boolean hasOther() {
        return switch (this) {
            case ATTACK_PLAYER, ATTACK_MOB, SHOOT_PLAYER, SHOOT_MOB, DEFEND_PLAYER, DEFEND_MOB,
                    KILL_PLAYER, KILL_MOB -> true;
            default -> false;
        };
    }
}
