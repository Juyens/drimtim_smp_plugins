package dev.drimtim.smppets.menu;

import static dev.drimtim.smppets.config.Messages.component;

import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.fragment.Cost;
import dev.drimtim.smppets.pet.PetService;
import dev.drimtim.smppets.pet.PetSkin;
import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import java.util.List;
import java.util.Objects;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** The looks of the pet that is out. The first one is always its own. */
final class SkinsMenu extends LayoutMenu {

    private final PetType type;
    private final List<PetSkin> skins;

    SkinsMenu(Menus menus, Player viewer, PetType type) {
        super(menus, viewer, menus.configuration().layouts().skins());
        this.type = type;
        boolean hide = menus.configuration().settings().hideLockedSkins();
        this.skins = type.skins().values().stream()
                .filter(skin -> !hide || PetService.hasPermission(viewer, skin))
                .toList();
    }

    @Override
    Values buttonValues(OwnerData data) {
        OwnedPet owned = menus().pet(viewer(), data, type);
        return petValues(type, owned, owned == null ? 1 : owned.level());
    }

    @Override
    int count(OwnerData data) {
        return menus().pet(viewer(), data, type) != null ? skins.size() + 1 : 0;
    }

    @Override
    void drawEntry(int slot, int index, OwnerData data) {
        OwnedPet owned = menus().pet(viewer(), data, type);
        if (owned == null) {
            return;
        }
        PetSkin skin = index == 0 ? null : skins.get(index - 1);
        Values values = petValues(type, owned, owned.level());
        boolean paid = skin == null || PetService.canWear(viewer(), owned, skin);
        withCost(values, data, skin == null || paid ? Cost.FREE : skin.cost());
        values.tag(component("skin", skin == null
                ? menus().get(MessageKey.MENU_ORIGINAL_SKIN)
                : Messages.format(skin.name())));
        values.tag(component("status", menus().get(status(data, owned, skin, paid))));
        button(slot, item(layout().entry("skin"), skin == null ? type.icon() : skin.icon(), values),
                click -> menus().service().chooseSkin(viewer(), type, skin));
    }

    private MessageKey status(OwnerData data, OwnedPet owned, @Nullable PetSkin skin, boolean paid) {
        String id = skin == null ? null : skin.id();
        if (Objects.equals(id, owned.skin())) {
            return MessageKey.MENU_STATUS_IN_USE;
        }
        if (skin == null || paid) {
            return MessageKey.MENU_STATUS_USE;
        }
        if (!PetService.hasPermission(viewer(), skin)) {
            return MessageKey.MENU_STATUS_NO_PERMISSION;
        }
        return skin.cost().isCoveredBy(data.fragments()) ? MessageKey.MENU_STATUS_READY : MessageKey.MENU_STATUS_LOCKED;
    }
}
