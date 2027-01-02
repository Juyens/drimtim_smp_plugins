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
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.momirealms.customnameplates.api.feature.nameplate.Nameplate;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/** The dialogs players see: the list of tags, and the one that asks before paying. */
final class TagsMenu {

    private static final String BUBBLES = "bubbles.send";
    /** The images behind the labels are made for this width. */
    private static final int BUTTON_WIDTH = 150;
    private static final int MIN_BODY_WIDTH = 300;
    /** The widest the game accepts. */
    private static final int MAX_WIDTH = 1024;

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
        Component info = Decorations.boxed(
                messages.get(MessageKey.MENU_BALANCE, text("balance", money(balance))),
                messages.color(MessageKey.BORDER_BALANCE));
        if (page.total() > 1) {
            info = row(info, Decorations.boxed(
                    messages.get(MessageKey.MENU_PAGE, text("page", page.number()), text("pages", page.total())),
                    messages.color(MessageKey.BORDER_PAGE)));
        }
        show(player, messages.get(MessageKey.MENU_TITLE), List.of(info, controls(player, page)),
                DialogType.multiAction(buttons).columns(settings.columns()).build());
    }

    /**
     * Text that can be clicked, over the tags. A dialog only has room for one button outside
     * of the list, and the Escape key presses it.
     */
    private Component controls(Player player, Page<Tag> page) {
        boolean shown = player.hasPermission(BUBBLES);
        Component bubbles = control(
                shown ? MessageKey.MENU_BUBBLES_ON : MessageKey.MENU_BUBBLES_OFF,
                shown ? MessageKey.BORDER_BUBBLES_ON : MessageKey.BORDER_BUBBLES_OFF,
                clicker -> toggleBubbles(clicker, page.number()))
                .hoverEvent(configuration.messages().get(MessageKey.TOOLTIP_BUBBLES));
        if (page.total() == 1) {
            return bubbles;
        }
        return row(
                page.hasPrevious()
                        ? control(MessageKey.MENU_PREVIOUS, MessageKey.BORDER_LINK, clicker -> open(clicker, page.number() - 1))
                        : control(MessageKey.MENU_PREVIOUS_NONE, MessageKey.BORDER_LINK_NONE, null),
                bubbles,
                page.hasNext()
                        ? control(MessageKey.MENU_NEXT, MessageKey.BORDER_LINK, clicker -> open(clicker, page.number() + 1))
                        : control(MessageKey.MENU_NEXT_NONE, MessageKey.BORDER_LINK_NONE, null));
    }

    private Component control(MessageKey label, MessageKey border, @Nullable Consumer<Player> onClick) {
        Messages messages = configuration.messages();
        Component box = Decorations.boxed(messages.get(label), messages.color(border));
        return onClick == null
                ? box
                : box.clickEvent(ClickEvent.callback(audience -> run(audience, onClick), ONE_CLICK));
    }

    private static Component row(Component... boxes) {
        return Component.join(JoinConfiguration.separator(Component.text("  ")), boxes);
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
        Component label = messages.get(MessageKey.MENU_TAG, component("tag", preview));
        return button(
                switch (tag.state()) {
                    case EQUIPPED -> Decorations.onBackground(label, Decorations.EQUIPPED);
                    case OWNED -> label;
                    case BUYABLE, TOO_EXPENSIVE -> Decorations.onBackground(label, Decorations.LOCKED);
                },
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
                List.of(messages.get(
                        buyable ? MessageKey.PURCHASE_BODY : MessageKey.PURCHASE_BODY_TOO_EXPENSIVE, values)),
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

    private void toggleBubbles(Player player, int page) {
        permissions.set(player.getUniqueId(), BUBBLES, !player.hasPermission(BUBBLES))
                .whenCompleteAsync((done, error) -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (error == null) {
                        open(player, page);
                    } else {
                        logger.error("Could not change the bubbles of {}", player.getName(), error);
                        fail(player);
                    }
                }, mainThread);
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

    private ActionButton button(Component label, @Nullable Component tooltip, Consumer<Player> onClick) {
        DialogAction action = DialogAction.customClick((response, audience) -> run(audience, onClick), ONE_CLICK);
        return ActionButton.create(label, tooltip, BUTTON_WIDTH, action);
    }

    private void run(Audience clicker, Consumer<Player> onClick) {
        if (clicker instanceof Player player) {
            mainThread.execute(() -> {
                if (player.isOnline()) {
                    onClick.accept(player);
                }
            });
        }
    }

    /** Nothing closes on a click: the next dialog replaces this one, without a flicker. */
    private void show(Player player, Component title, List<Component> body, DialogType type) {
        Settings settings = configuration.settings();
        int width = Math.min(MAX_WIDTH, Math.max(MIN_BODY_WIDTH, settings.columns() * BUTTON_WIDTH));
        player.showDialog(Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(title)
                        .pause(false)
                        .afterAction(DialogAfterAction.NONE)
                        .body(body.stream().map(text -> DialogBody.plainMessage(text, width)).toList())
                        .build())
                .type(type)));
    }
}
