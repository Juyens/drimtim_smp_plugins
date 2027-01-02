package dev.drimtim.smptags;

/** What a tag is to a player, in the order the menu shows them. */
enum TagState {
    EQUIPPED(MessageKey.TOOLTIP_EQUIPPED),
    OWNED(MessageKey.TOOLTIP_OWNED),
    BUYABLE(MessageKey.TOOLTIP_BUY),
    TOO_EXPENSIVE(MessageKey.TOOLTIP_TOO_EXPENSIVE);

    private final MessageKey tooltip;

    TagState(MessageKey tooltip) {
        this.tooltip = tooltip;
    }

    /** Staff can equip a tag to someone who doesn't own it, and then it can still be taken off. */
    static TagState of(boolean equipped, boolean owned, double price, double balance) {
        if (equipped) {
            return EQUIPPED;
        }
        if (owned) {
            return OWNED;
        }
        return price <= balance ? BUYABLE : TOO_EXPENSIVE;
    }

    MessageKey tooltip() {
        return tooltip;
    }
}
