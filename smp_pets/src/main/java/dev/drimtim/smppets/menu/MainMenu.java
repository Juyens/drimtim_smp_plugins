package dev.drimtim.smppets.menu;

import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import java.util.List;
import org.bukkit.entity.Player;

/** The pets the player has. Clicking one brings it out. */
final class MainMenu extends LayoutMenu {

    MainMenu(Menus menus, Player viewer) {
        super(menus, viewer, menus.configuration().layouts().main());
    }

    private List<PetType> owned(OwnerData data) {
        return menus().configuration().catalog().pets().values().stream()
                .filter(type -> menus().pet(viewer(), data, type) != null)
                .toList();
    }

    @Override
    Values buttonValues(OwnerData data) {
        return new Values();
    }

    @Override
    int count(OwnerData data) {
        return owned(data).size();
    }

    @Override
    void drawEntry(int slot, int index, OwnerData data) {
        PetType type = owned(data).get(index);
        OwnedPet owned = menus().pet(viewer(), data, type);
        Values values = petValues(type, owned, owned == null ? 1 : owned.level());
        button(slot, item(layout().entry("pet"), type.icon(), values), click -> {
            viewer().closeInventory();
            menus().service().summon(viewer(), type);
        });
    }
}
