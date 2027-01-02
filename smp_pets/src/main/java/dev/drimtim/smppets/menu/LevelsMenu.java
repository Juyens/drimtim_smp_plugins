package dev.drimtim.smppets.menu;

import dev.drimtim.smppets.fragment.Cost;
import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** The path of levels of the pet that is out. Only the next one can be clicked. */
final class LevelsMenu extends LayoutMenu {

    private final PetType type;

    LevelsMenu(Menus menus, Player viewer, PetType type) {
        super(menus, viewer, menus.configuration().layouts().levels());
        this.type = type;
    }

    @Override
    Values buttonValues(OwnerData data) {
        OwnedPet owned = menus().pet(viewer(), data, type);
        return petValues(type, owned, owned == null ? 1 : owned.level());
    }

    @Override
    int count(OwnerData data) {
        return menus().pet(viewer(), data, type) != null ? type.maxLevel() : 0;
    }

    @Override
    void drawEntry(int slot, int index, OwnerData data) {
        OwnedPet owned = menus().pet(viewer(), data, type);
        if (owned == null) {
            return;
        }
        int level = index + 1;
        boolean unlocked = level <= owned.level();
        Cost cost = unlocked ? Cost.FREE : type.levels().get(level - 2);
        Values values = withCost(petValues(type, owned, level), data, cost);
        ItemStack icon = item(layout().entry(unlocked ? "unlocked" : "locked"), type.icon(), values);
        icon.setAmount(Math.min(level, icon.getMaxStackSize()));
        if (level == owned.level() + 1) {
            button(slot, icon, click -> menus().service().levelUp(viewer(), type));
        } else {
            icon(slot, icon);
        }
    }
}
