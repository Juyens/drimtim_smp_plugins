package dev.drimtim.smppets.menu;

import static dev.drimtim.smppets.config.Messages.component;
import static dev.drimtim.smppets.config.Messages.text;

import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.fragment.Cost;
import dev.drimtim.smppets.item.ItemSpec;
import dev.drimtim.smppets.pet.ActivePets;
import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

/** A menu drawn from its file: fixed buttons, and a list of things over several pages. */
abstract class LayoutMenu extends Menu {

    private final Menus menus;
    private final Layout layout;
    private int page;

    LayoutMenu(Menus menus, Player viewer, Layout layout, TagResolver... title) {
        super(viewer, layout.size() / 9, Messages.format(layout.title(), title));
        this.menus = menus;
        this.layout = layout;
    }

    /** What to fill the fixed buttons with. */
    abstract Values buttonValues(OwnerData data);

    /** How many things there are in total. */
    abstract int count(OwnerData data);

    abstract void drawEntry(int slot, int index, OwnerData data);

    @Override
    final void draw() {
        OwnerData data = menus.data(viewer());
        int count = count(data);
        int perPage = layout.slots().size();
        int pages = perPage == 0 ? 1 : Math.max(1, Math.ceilDiv(count, perPage));
        page = Math.min(page, pages - 1);

        Values values = buttonValues(data);
        layout.buttons().forEach((slot, button) -> {
            Action action = button.action();
            if (action == null) {
                icon(slot, item(button.item(), null, values));
            } else if (isUseful(action, data, pages)) {
                button(slot, item(button.item(), null, values), click -> run(action));
            } else {
                // The same filler that goes around it, so there is no hole.
                filler(slot).ifPresent(filler -> icon(slot, item(filler, null, values)));
            }
        });
        for (int i = 0; i < perPage && page * perPage + i < count; i++) {
            drawEntry(layout.slots().get(i), page * perPage + i, data);
        }
    }

    /** Hides the buttons that would do nothing right now. */
    private boolean isUseful(Action action, OwnerData data, int pages) {
        return switch (action) {
            case PREVIOUS_PAGE -> page > 0;
            case NEXT_PAGE -> page < pages - 1;
            case REMOVE -> data.active() != null;
            default -> true;
        };
    }

    /** The nearest decoration in the same row. */
    private Optional<ItemTemplate> filler(int slot) {
        int row = slot / 9;
        return layout.buttons().entrySet().stream()
                .filter(entry -> entry.getKey() / 9 == row && entry.getValue().action() == null)
                .min(Comparator.comparingInt(entry -> Math.abs(entry.getKey() - slot)))
                .map(entry -> entry.getValue().item());
    }

    private void run(Action action) {
        switch (action) {
            case PREVIOUS_PAGE -> {
                page--;
                redraw();
            }
            case NEXT_PAGE -> {
                page++;
                redraw();
            }
            default -> menus.run(viewer(), action);
        }
    }

    final Menus menus() {
        return menus;
    }

    final Layout layout() {
        return layout;
    }

    /** @param icon used when the file doesn't say which item it is */
    final ItemStack item(ItemTemplate template, @Nullable ItemSpec icon, Values values) {
        ItemSpec item = template.item() != null ? template.item() : icon;
        List<Component> lore = new ArrayList<>();
        template.lore().forEach(line -> values.addLine(lore, line));
        return (item == null ? ItemSpec.of(Material.PAPER) : item)
                .create(Messages.format(template.name(), values.tags()), lore);
    }

    /** What is known about a pet: {@code <pet>}, {@code <type>}, {@code <level>}, {@code <abilities>}... */
    final Values petValues(PetType type, @Nullable OwnedPet owned, int level) {
        List<Component> description = type.lore().stream().map(Messages::format).toList();
        return new Values()
                .tag(component("pet", ActivePets.displayName(type, owned)))
                .tag(component("type", Messages.format(type.name())))
                .tag(text("owner", viewer().getName()))
                .tag(text("level", level))
                .tag(text("max", type.maxLevel()))
                .lines("description", description)
                .lines("abilities", menus.abilities(type, level));
    }

    /** Adds {@code <fragments>}, one line per type, and {@code <progress>}, from 0 to 100. */
    final Values withCost(Values values, OwnerData data, Cost cost) {
        return values.lines("fragments", menus.progress(data, cost)).tag(text("progress", percent(data, cost)));
    }

    private static int percent(OwnerData data, Cost cost) {
        return cost.amounts().entrySet().stream()
                .mapToInt(entry -> (int) Math.min(100L, 100L * data.fragments(entry.getKey()) / entry.getValue()))
                .min().orElse(100);
    }

    /** The words to fill in. Some are a single text, and others take as many lines as needed. */
    static final class Values {

        private final List<TagResolver> tags = new ArrayList<>();
        private final Map<String, List<Component>> lines = new HashMap<>();

        Values tag(TagResolver tag) {
            tags.add(tag);
            return this;
        }

        Values lines(String name, List<Component> values) {
            lines.put(name, values);
            return this;
        }

        TagResolver tags() {
            return TagResolver.resolver(tags);
        }

        /** A line with a list in it is repeated for each value, and left out if there are none. */
        void addLine(List<Component> lore, String line) {
            for (Map.Entry<String, List<Component>> entry : lines.entrySet()) {
                if (line.contains("<" + entry.getKey() + ">")) {
                    entry.getValue().forEach(value -> lore.add(
                            Messages.format(line, tags(), component(entry.getKey(), value))));
                    return;
                }
            }
            lore.add(Messages.format(line, tags()));
        }
    }
}
