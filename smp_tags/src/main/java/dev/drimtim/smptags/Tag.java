package dev.drimtim.smptags;

import java.util.Comparator;

/** A tag as one player sees it in the menu. */
record Tag(String id, String name, double price, TagState state) {

    /** What the player has goes first, and then the rest from cheapest to most expensive. */
    static final Comparator<Tag> MENU_ORDER = Comparator
            .comparing((Tag tag) -> tag.state() == TagState.TOO_EXPENSIVE ? TagState.BUYABLE : tag.state())
            .thenComparingDouble(Tag::price)
            .thenComparing(Tag::id);
}
