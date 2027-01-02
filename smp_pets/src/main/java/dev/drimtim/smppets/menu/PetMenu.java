package dev.drimtim.smppets.menu;

import static dev.drimtim.smppets.config.Messages.component;
import static dev.drimtim.smppets.config.Messages.text;

import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.fragment.Cost;
import dev.drimtim.smppets.item.ItemSpec;
import dev.drimtim.smppets.model.MountMode;
import dev.drimtim.smppets.pet.ActivePet;
import dev.drimtim.smppets.pet.ActivePets;
import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** What can be done with one of the player's pets. */
final class PetMenu extends Menu {

    private static final int ROWS = 3;
    private static final int BACK = 18;

    private final Menus menus;
    private final PetType type;

    PetMenu(Menus menus, Player viewer, PetType type) {
        super(viewer, ROWS, menus.get(MessageKey.MENU_PET_TITLE, component("pet", Messages.format(type.name()))));
        this.menus = menus;
        this.type = type;
    }

    @Override
    void draw() {
        OwnerData data = menus.data(viewer());
        OwnedPet owned = data.pets().get(type.id());
        button(BACK, menus.item(Material.ARROW, MessageKey.MENU_BACK), click -> menus.openCollection(viewer(), 0));
        if (owned == null) {
            return;
        }
        List<Component> lore = new ArrayList<>();
        type.lore().forEach(line -> lore.add(Messages.format(line)));
        lore.add(menus.get(MessageKey.MENU_COLLECTION_LEVEL,
                text("level", owned.level()), text("max", type.maxLevel())));
        CollectionMenu.addAbilities(menus, lore, type, owned.level());
        icon(4, type.icon().create(ActivePets.displayName(type, owned), lore));

        boolean active = type.id().equals(data.active());
        if (active) {
            button(10, menus.item(Material.LEAD, MessageKey.MENU_PET_DISMISS),
                    click -> menus.service().dismiss(viewer()));
            drawActive();
        } else {
            button(10, menus.item(Material.BONE, MessageKey.MENU_PET_SUMMON),
                    click -> menus.service().summon(viewer(), type));
        }
        if (!type.skins().isEmpty()) {
            button(14, menus.item(Material.LEATHER, MessageKey.MENU_PET_SKINS),
                    click -> menus.openSkins(viewer(), type, 0));
        }
        drawLevelUp(data, owned);
    }

    /** What only makes sense while the pet is out. */
    private void drawActive() {
        ActivePet pet = menus.pets().of(viewer());
        boolean sitting = pet != null && pet.isSitting();
        button(11, menus.item(sitting ? Material.LIME_CARPET : Material.RED_CARPET,
                sitting ? MessageKey.MENU_PET_FOLLOW : MessageKey.MENU_PET_SIT), click -> {
            menus.service().toggleSitting(viewer());
            redraw();
        });
        if (type.mount() != MountMode.NONE) {
            button(12, menus.item(Material.SADDLE, MessageKey.MENU_PET_RIDE), click -> {
                viewer().closeInventory();
                menus.service().ride(viewer());
            });
        }
        button(13, menus.item(Material.NAME_TAG, MessageKey.MENU_PET_RENAME), click -> {
            viewer().closeInventory();
            menus.service().promptRename(viewer());
        });
    }

    private void drawLevelUp(OwnerData data, OwnedPet owned) {
        Cost cost = type.nextLevelCost(owned.level());
        if (cost == null) {
            if (type.maxLevel() > 1) {
                icon(16, menus.item(Material.NETHER_STAR, MessageKey.MENU_PET_MAX_LEVEL));
            }
            return;
        }
        List<Component> lore = new ArrayList<>();
        CollectionMenu.addAbilities(menus, lore, type, owned.level() + 1);
        lore.add(Component.empty());
        menus.addProgress(lore, data, cost);
        lore.add(menus.get(cost.isCoveredBy(data.fragments())
                ? MessageKey.MENU_PET_LEVEL_UP_HINT
                : MessageKey.MENU_PET_LEVEL_LOCKED));
        button(16, ItemSpec.of(Material.EXPERIENCE_BOTTLE).create(
                menus.get(MessageKey.MENU_PET_LEVEL_UP, text("level", owned.level() + 1)), lore), click -> {
            if (click.isShiftClick()) {
                menus.service().levelUp(viewer(), type);
            }
        });
    }
}
