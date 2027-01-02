package dev.drimtim.smppack;

import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.DialogBase.DialogAfterAction;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.List;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.configuration.ConfigurationSection;

/** What a player sees while the pack is being built, instead of a screen that looks frozen. */
record WaitingScreen(Component title, List<String> lines, String time, String late, Component cancel) {

    private static final int WIDTH = 300;
    private static final int BUTTON_WIDTH = 150;
    private static final int BLOCKS = 24;
    /** Callbacks don't run before the player has entered, so the click is told apart by its key. */
    static final Key CANCEL = Key.key("smppack", "cancel");

    /** @param config the {@code waiting} section */
    static WaitingScreen read(ConfigurationSection config) {
        return new WaitingScreen(
                text(config.getString("waiting.title", "")),
                List.copyOf(config.getStringList("waiting.lines")),
                config.getString("waiting.time", ""),
                config.getString("waiting.late", ""),
                text(config.getString("waiting.cancel", "")));
    }

    void show(PlayerConfigurationConnection connection, Duration elapsed, Duration left) {
        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(title)
                        .canCloseWithEscape(false)
                        .pause(false)
                        .afterAction(DialogAfterAction.NONE)
                        .body(List.of(DialogBody.plainMessage(body(elapsed, left), WIDTH)))
                        .build())
                .type(DialogType.notice(ActionButton.create(
                        cancel, null, BUTTON_WIDTH, DialogAction.customClick(CANCEL, null)))));
        connection.getAudience().showDialog(dialog);
    }

    Component body(Duration elapsed, Duration left) {
        // Rounded up to five seconds, since it is not more precise than that.
        long seconds = Math.ceilDiv(left.toSeconds(), 5) * 5;
        Component remaining = seconds > 0
                ? MiniMessage.miniMessage().deserialize(time, Placeholder.unparsed("seconds", Long.toString(seconds)))
                : text(late);
        return MiniMessage.miniMessage().deserialize(
                String.join("<newline>", lines),
                Placeholder.component("time", remaining),
                Placeholder.unparsed("done", "█".repeat(done(elapsed, left))),
                Placeholder.unparsed("left", "█".repeat(BLOCKS - done(elapsed, left))));
    }

    /** It never fills up before the pack is ready, since the time is only an estimate. */
    static int done(Duration elapsed, Duration left) {
        long blocks = BLOCKS * Math.max(0, elapsed.toMillis()) / Math.max(1, elapsed.plus(left).toMillis());
        return (int) Math.min(blocks, BLOCKS - 1);
    }

    private static Component text(String message) {
        return MiniMessage.miniMessage().deserialize(message);
    }
}
