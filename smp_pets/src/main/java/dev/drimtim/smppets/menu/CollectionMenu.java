package dev.drimtim.smppets.menu;

import static dev.drimtim.smppets.config.Messages.text;

import dev.drimtim.smppets.ability.Ability;
import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.item.ItemSpec;
import dev.drimtim.smppets.pet.ActivePets;
import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

/** Every pet there is: the ones unlocked, and how far the rest are. */
final class CollectionMenu extends Menu {

    private static final int ROWS = 6;
    private static final int LAST_ROW = 45;

    private final Menus menus;
    private final int page;

    CollectionMenu(Menus menus, Player viewer, int page) {
        super(viewer, ROWS, menus.get(MessageKey.MENU_COLLECTION_TITLE));
        this.menus = menus;
        this.page = page;
    }

    @Override
    void draw() {
        List<PetType> types = List.copyOf(menus.configuration().catalog().pets().values());
        OwnerData data = menus.data(viewer());
        int first = page * LAST_ROW;
        for (int slot = 0; slot < LAST_ROW && first + slot < types.size(); slot++) {
            PetType type = types.get(first + slot);
            OwnedPet owned = data.pets().get(type.id());
            button(slot, icon(type, data, owned), click -> click(type, owned != null, click));
        }
        menus.addPages(this, LAST_ROW, page, Math.ceilDiv(types.size(), LAST_ROW),
                target -> menus.openCollection(viewer(), target));
    }

    private void click(PetType type, boolean owned, ClickType click) {
        if (!owned) {
            // Spending can't be undone, so a stray click is not enough.
            if (click.isShiftClick()) {
                menus.service().unlock(viewer(), type);
            }
        } else if (click.isRightClick()) {
            menus.openPet(viewer(), type);
        } else if (type.id().equals(menus.data(viewer()).active())) {
            menus.service().dismiss(viewer());
        } else {
            menus.service().summon(viewer(), type);
        }
    }

    private ItemStack icon(PetType type, OwnerData data, @Nullable OwnedPet owned) {
        boolean active = type.id().equals(data.active());
        List<Component> lore = new ArrayList<>();
        type.lore().forEach(line -> lore.add(Messages.format(line)));
        if (owned != null) {
            lore.add(menus.get(MessageKey.MENU_COLLECTION_LEVEL,
                    text("level", owned.level()), text("max", type.maxLevel())));
        }
        addAbilities(menus, lore, type, owned == null ? 1 : owned.level());
        lore.add(Component.empty());
        if (owned != null) {
            lore.add(menus.get(active ? MessageKey.MENU_COLLECTION_DISMISS : MessageKey.MENU_COLLECTION_SUMMON));
            lore.add(menus.get(MessageKey.MENU_COLLECTION_OPTIONS));
        } else {
            lore.add(menus.get(type.unlock().isFree()
                    ? MessageKey.MENU_COLLECTION_FREE
                    : MessageKey.MENU_COLLECTION_COST));
            menus.addProgress(lore, data, type.unlock());
            lore.add(menus.get(type.unlock().isCoveredBy(data.fragments())
                    ? MessageKey.MENU_COLLECTION_READY
                    : MessageKey.MENU_COLLECTION_LOCKED));
        }
        ItemSpec look = owned == null ? ItemSpec.of(Material.GRAY_DYE) : withGlint(type.icon(), active);
        return look.create(ActivePets.displayName(type, owned), lore);
    }

    private static ItemSpec withGlint(ItemSpec icon, boolean glint) {
        return new ItemSpec(icon.material(), icon.model(), icon.texture(), icon.glint() || glint);
    }

    static void addAbilities(Menus menus, List<Component> lore, PetType type, int level) {
        if (type.abilities().isEmpty()) {
            return;
        }
        lore.add(Component.empty());
        lore.add(menus.get(MessageKey.MENU_COLLECTION_ABILITIES));
        for (Ability ability : type.abilities()) {
            boolean usable = level >= ability.minLevel();
            lore.add(menus.get(
                    usable ? MessageKey.MENU_COLLECTION_ABILITY : MessageKey.MENU_COLLECTION_ABILITY_LOCKED,
                    Messages.component("ability",
                            Messages.format(ability.description().at(Math.max(level, ability.minLevel())))),
                    text("level", ability.minLevel())));
        }
    }
}
