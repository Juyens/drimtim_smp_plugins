package dev.drimtim.smppets.menu;

import static dev.drimtim.smppets.config.Messages.component;

import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.pet.PetAccess;
import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnerData;
import java.util.List;
import org.bukkit.entity.Player;

/** Every pet there is, with the fragments each one takes. Clicking one unlocks it. */
final class UnlockMenu extends LayoutMenu {

    private final List<PetType> types;

    UnlockMenu(Menus menus, Player viewer) {
        super(menus, viewer, menus.configuration().layouts().unlock());
        this.types = List.copyOf(menus.configuration().catalog().pets().values());
    }

    @Override
    Values buttonValues(OwnerData data) {
        return new Values();
    }

    @Override
    int count(OwnerData data) {
        return types.size();
    }

    @Override
    void drawEntry(int slot, int index, OwnerData data) {
        PetType type = types.get(index);
        boolean owned = PetAccess.isUnlocked(data, type.id());
        Values values = petValues(type, null, 1);
        if (owned) {
            values.lines("fragments", List.of());
        } else {
            withCost(values, data, type.unlock());
        }
        MessageKey status = owned ? MessageKey.MENU_STATUS_OWNED
                : type.unlock().isCoveredBy(data.fragments()) ? MessageKey.MENU_STATUS_READY
                : MessageKey.MENU_STATUS_LOCKED;
        values.tag(component("status", menus().get(status)));
        button(slot, item(layout().entry("pet"), type.icon(), values), click -> {
            if (!owned) {
                viewer().closeInventory();
                menus().service().unlock(viewer(), type);
            }
        });
    }
}
