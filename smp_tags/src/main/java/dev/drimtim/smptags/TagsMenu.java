package dev.drimtim.smptags;

import static dev.drimtim.smptags.Messages.component;
import static dev.drimtim.smptags.Messages.text;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.DialogBase.DialogAfterAction;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.momirealms.customnameplates.api.feature.nameplate.Nameplate;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/** The dialogs players see: the list of tags, and the one that asks before paying. */
final class TagsMenu {

    private static final String BUBBLES = "bubbles.send";
    private static final int BODY_WIDTH = 300;

    /** Every time the menu opens its buttons are new, so old ones don't have to last. */
    private static final ClickCallback.Options ONE_CLICK = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(10))
            .build();

    private final Configuration configuration;
    private final Nameplates nameplates;
    private final Permissions permissions;
    private final Shop shop;
    private final Executor mainThread;
    private final Logger logger;

    TagsMenu(
            Configuration configuration,
            Nameplates nameplates,
            Permissions permissions,
            Shop shop,
            Executor mainThread,
            Logger logger) {
        this.configuration = configuration;
        this.nameplates = nameplates;
        this.permissions = permissions;
        this.shop = shop;
        this.mainThread = mainThread;
        this.logger = logger;
    }

    void open(Player player) {
        open(player, 1);
    }

    private void open(Player player, int pageNumber) {
        Messages messages = configuration.messages();
        if (!nameplates.isReady(player)) {
            player.closeDialog();
            messages.send(player, MessageKey.CHAT_LOADING);
            return;
        }
        Settings settings = configuration.settings();
        double balance = shop.balance(player);
        List<Tag> tags = nameplates.all().stream()
                .map(nameplate -> tag(player, nameplate, balance))
                .sorted(Tag.MENU_ORDER)
                .toList();
        Page<Tag> page = Page.of(tags, settings.pageSize(), pageNumber);

        List<ActionButton> buttons = new ArrayList<>();
        for (Tag tag : page.items()) {
            buttons.add(tagButton(player, tag, balance, page.number()));
        }
        // Full rows keep the buttons below in their place.
        while (buttons.size() % settings.columns() != 0) {
            buttons.add(button(messages.get(MessageKey.MENU_SOON), null, null));
        }
        if (page.total() > 1) {
            buttons.add(page.hasPrevious()
                    ? button(messages.get(MessageKey.MENU_PREVIOUS), null, clicker -> open(clicker, page.number() - 1))
                    : button(messages.get(MessageKey.MENU_PREVIOUS_NONE), null, null));
        }
        buttons.add(bubblesButton(player, page.number()));
        if (page.total() > 1) {
            buttons.add(page.hasNext()
                    ? button(messages.get(MessageKey.MENU_NEXT), null, clicker -> open(clicker, page.number() + 1))
                    : button(messages.get(MessageKey.MENU_NEXT_NONE), null, null));
        }

        Component header = messages.get(
                page.total() > 1 ? MessageKey.MENU_HEADER : MessageKey.MENU_HEADER_SINGLE,
                text("balance", money(balance)),
                text("page", page.number()),
                text("pages", page.total()));
        show(player, messages.get(MessageKey.MENU_TITLE), header,
                DialogType.multiAction(buttons).columns(settings.columns()).build());
    }

    private Tag tag(Player player, Nameplate nameplate, double balance) {
        String id = nameplate.id();
        double price = configuration.settings().priceOf(id);
        TagState state = TagState.of(
                nameplates.isEquipped(player, id), player.hasPermission(Nameplates.permission(id)), price, balance);
        return new Tag(id, Nameplates.nameOf(nameplate), price, state);
    }

    private ActionButton tagButton(Player player, Tag tag, double balance, int page) {
        Messages messages = configuration.messages();
        Nameplate nameplate = nameplates.find(tag.id());
        Component preview = nameplate == null ? Component.text(tag.name()) : nameplates.preview(player, nameplate);
        return button(
                messages.get(
                        tag.state() == TagState.EQUIPPED ? MessageKey.MENU_TAG_EQUIPPED : MessageKey.MENU_TAG,
                        component("tag", preview)),
                messages.get(tag.state().tooltip(), values(tag, balance)),
                clicker -> click(clicker, tag.id(), page));
    }

    /** What the button does is decided now, since things may have changed since it was drawn. */
    private void click(Player player, String id, int page) {
        Nameplate nameplate = nameplates.find(id);
        if (nameplate == null || !nameplates.isReady(player)) {
            open(player, page);
            return;
        }
        Tag tag = tag(player, nameplate, shop.balance(player));
        switch (tag.state()) {
            case EQUIPPED -> {
                nameplates.unequip(player);
                open(player, page);
            }
            case OWNED -> {
                nameplates.equip(player, id);
                open(player, page);
            }
            case BUYABLE, TOO_EXPENSIVE -> askToBuy(player, nameplate, tag, page);
        }
    }

    private void askToBuy(Player player, Nameplate nameplate, Tag tag, int page) {
        Messages messages = configuration.messages();
        boolean buyable = tag.state() == TagState.BUYABLE;
        TagResolver values = TagResolver.resolver(
                values(tag, shop.balance(player)), component("tag", nameplates.preview(player, nameplate)));
        Consumer<Player> back = clicker -> open(clicker, page);
        DialogType type = buyable
                ? DialogType.confirmation(
                        button(messages.get(MessageKey.PURCHASE_CONFIRM), null, clicker -> buy(clicker, tag, page)),
                        button(messages.get(MessageKey.PURCHASE_CANCEL), null, back))
                : DialogType.notice(button(messages.get(MessageKey.PURCHASE_BACK), null, back));
        if (!buyable) {
            player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1, 1);
        }
        show(player,
                messages.get(MessageKey.PURCHASE_TITLE, values),
                messages.get(buyable ? MessageKey.PURCHASE_BODY : MessageKey.PURCHASE_BODY_TOO_EXPENSIVE, values),
                type);
    }

    /** @param shown the tag as it was when the player accepted the price */
    private void buy(Player player, Tag shown, int page) {
        Nameplate nameplate = nameplates.find(shown.id());
        Tag current = nameplate == null ? null : tag(player, nameplate, shop.balance(player));
        if (!shown.equals(current)) {
            click(player, shown.id(), page);
            return;
        }
        shop.buy(player, shown.id(), shown.price(), result -> {
            if (!player.isOnline()) {
                return;
            }
            Messages messages = configuration.messages();
            switch (result) {
                case BOUGHT -> {
                    player.playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 1, 1);
                    messages.send(player, MessageKey.CHAT_BOUGHT, text("name", shown.name()));
                    open(player, page);
                }
                case NOT_ENOUGH_MONEY -> click(player, shown.id(), page);
                case FAILED -> fail(player);
            }
        });
    }

    private ActionButton bubblesButton(Player player, int page) {
        Messages messages = configuration.messages();
        return button(
                messages.get(player.hasPermission(BUBBLES) ? MessageKey.MENU_BUBBLES_ON : MessageKey.MENU_BUBBLES_OFF),
                messages.get(MessageKey.TOOLTIP_BUBBLES),
                clicker -> permissions.set(clicker.getUniqueId(), BUBBLES, !clicker.hasPermission(BUBBLES))
                        .whenCompleteAsync((done, error) -> {
                            if (error != null) {
                                logger.error("Could not change the bubbles of {}", clicker.getName(), error);
                                fail(clicker);
                            } else if (clicker.isOnline()) {
                                open(clicker, page);
                            }
                        }, mainThread));
    }

    private void fail(Player player) {
        player.closeDialog();
        configuration.messages().send(player, MessageKey.CHAT_FAILED);
    }

    private static TagResolver values(Tag tag, double balance) {
        return TagResolver.resolver(
                text("name", tag.name()),
                text("price", money(tag.price())),
                text("balance", money(balance)),
                text("left", money(Math.max(0, balance - tag.price()))),
                text("missing", money(Math.max(0, tag.price() - balance))));
    }

    /** DecimalFormat can't be shared between threads, and this is cheap enough to create. */
    static String money(double amount) {
        return new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(amount);
    }

    private ActionButton button(Component label, @Nullable Component tooltip, @Nullable Consumer<Player> onClick) {
        DialogAction action = onClick == null ? null : DialogAction.customClick((response, audience) -> {
            if (audience instanceof Player player) {
                mainThread.execute(() -> {
                    if (player.isOnline()) {
                        onClick.accept(player);
                    }
                });
            }
        }, ONE_CLICK);
        return ActionButton.create(label, tooltip, configuration.settings().buttonWidth(), action);
    }

    /** Nothing closes on a click: the next dialog replaces this one, without a flicker. */
    private static void show(Player player, Component title, Component body, DialogType type) {
        player.showDialog(Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(title)
                        .pause(false)
                        .afterAction(DialogAfterAction.NONE)
                        .body(List.of(DialogBody.plainMessage(body, BODY_WIDTH)))
                        .build())
                .type(type)));
    }
}
