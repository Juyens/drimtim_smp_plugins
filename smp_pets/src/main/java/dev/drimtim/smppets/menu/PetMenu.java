package dev.drimtim.smppets.menu;

import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import org.bukkit.entity.Player;

/** What can be done with the pet that is out. Every button comes from the file. */
final class PetMenu extends LayoutMenu {

    private final PetType type;

    PetMenu(Menus menus, Player viewer, PetType type) {
        super(menus, viewer, menus.configuration().layouts().pet());
        this.type = type;
    }

    @Override
    Values buttonValues(OwnerData data) {
        OwnedPet owned = menus().pet(viewer(), data, type);
        return petValues(type, owned, owned == null ? 1 : owned.level());
    }

    @Override
    int count(OwnerData data) {
        return 0;
    }

    @Override
    void drawEntry(int slot, int index, OwnerData data) {
        throw new IllegalStateException("This menu has no entries");
    }
}
