package dev.drimtim.smptags;

import java.util.Comparator;

/** A tag as one player sees it in the menu. */
record Tag(String id, String name, double price, TagState state) {

    /** It doesn't depend on the player, so nothing moves when they buy or equip one. */
    static final Comparator<Tag> MENU_ORDER = Comparator.comparingDouble(Tag::price).thenComparing(Tag::id);
}
