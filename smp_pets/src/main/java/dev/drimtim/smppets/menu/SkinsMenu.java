package dev.drimtim.smppets.menu;

import static dev.drimtim.smppets.config.Messages.component;

import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.pet.PetService;
import dev.drimtim.smppets.pet.PetSkin;
import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The looks of one pet. The first one is always its own. */
final class SkinsMenu extends Menu {

    private static final int ROWS = 5;
    private static final int LAST_ROW = 36;
    private static final int BACK = 40;

    private final Menus menus;
    private final PetType type;
    private final int page;

    SkinsMenu(Menus menus, Player viewer, PetType type, int page) {
        super(viewer, ROWS, menus.get(MessageKey.MENU_SKINS_TITLE, component("pet", Messages.format(type.name()))));
        this.menus = menus;
        this.type = type;
        this.page = page;
    }

    @Override
    void draw() {
        OwnerData data = menus.data(viewer());
        OwnedPet owned = data.pets().get(type.id());
        button(BACK, menus.item(Material.ARROW, MessageKey.MENU_BACK), click -> menus.openPet(viewer(), type));
        if (owned == null) {
            return;
        }
        List<PetSkin> skins = List.copyOf(type.skins().values());
        int total = skins.size() + 1;
        for (int slot = 0; slot < LAST_ROW && page * LAST_ROW + slot < total; slot++) {
            int index = page * LAST_ROW + slot;
            if (index == 0) {
                drawDefault(slot, owned);
            } else {
                drawSkin(slot, skins.get(index - 1), data, owned);
            }
        }
        menus.addPages(this, LAST_ROW, page, Math.ceilDiv(total, LAST_ROW),
                target -> menus.openSkins(viewer(), type, target));
    }

    private void drawDefault(int slot, OwnedPet owned) {
        boolean inUse = owned.skin() == null;
        Component status = menus.get(inUse ? MessageKey.MENU_SKINS_IN_USE : MessageKey.MENU_SKINS_USE);
        button(slot, type.icon().create(menus.get(MessageKey.MENU_SKINS_DEFAULT), List.of(status)), click -> {
            if (!inUse) {
                menus.service().chooseSkin(viewer(), type, null);
            }
        });
    }

    private void drawSkin(int slot, PetSkin skin, OwnerData data, OwnedPet owned) {
        boolean inUse = skin.id().equals(owned.skin());
        boolean wearable = PetService.canWear(viewer(), owned, skin);
        List<Component> lore = new ArrayList<>();
        if (inUse) {
            lore.add(menus.get(MessageKey.MENU_SKINS_IN_USE));
        } else if (wearable) {
            lore.add(menus.get(MessageKey.MENU_SKINS_USE));
        } else if (!PetService.hasPermission(viewer(), skin)) {
            lore.add(menus.get(MessageKey.MENU_SKINS_NO_PERMISSION));
        } else {
            menus.addProgress(lore, data, skin.cost());
            lore.add(menus.get(skin.cost().isCoveredBy(data.fragments())
                    ? MessageKey.MENU_SKINS_READY
                    : MessageKey.MENU_SKINS_LOCKED));
        }
        button(slot, skin.icon().create(Messages.format(skin.name()), lore), click -> {
            if (!inUse && (wearable || click.isShiftClick())) {
                menus.service().chooseSkin(viewer(), type, skin);
            }
        });
    }
}
