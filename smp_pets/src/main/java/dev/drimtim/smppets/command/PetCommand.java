package dev.drimtim.smppets.command;

import static dev.drimtim.smppets.config.Messages.component;
import static dev.drimtim.smppets.config.Messages.text;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.drimtim.smppets.Tasks;
import dev.drimtim.smppets.config.Configuration;
import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.fragment.FragmentService;
import dev.drimtim.smppets.fragment.FragmentType;
import dev.drimtim.smppets.menu.Menus;
import dev.drimtim.smppets.pet.ActivePets;
import dev.drimtim.smppets.pet.Displays;
import dev.drimtim.smppets.pet.OwnerCache;
import dev.drimtim.smppets.pet.PetService;
import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnerData;
import dev.drimtim.smppets.storage.PetRepository;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Collection;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/** {@code /pet}, for players to use their pets and for staff to manage them. */
public final class PetCommand {

    private static final String USE = "smppets.use";
    private static final String ADMIN = "smppets.admin";
    private static final String PLAYER = "player";
    private static final String PET = "pet";
    private static final String TYPE = "type";
    private static final String AMOUNT = "amount";
    private static final String LEVEL = "level";
    private static final String NAME = "name";
    private static final int MAX_ITEMS = 64 * 36;
    private static final double DISPLAY_RADIUS = 10;

    private final Server server;
    private final Configuration configuration;
    private final PetRepository repository;
    private final Tasks tasks;
    private final OwnerCache owners;
    private final PetService service;
    private final FragmentService fragments;
    private final Menus menus;
    private final Displays displays;
    private final Runnable onReload;
    private final Logger logger;

    /** @param onReload brings what is in the world up to date after the files change */
    public PetCommand(
            Server server,
            Configuration configuration,
            PetRepository repository,
            Tasks tasks,
            OwnerCache owners,
            PetService service,
            FragmentService fragments,
            Menus menus,
            Displays displays,
            Runnable onReload,
            Logger logger) {
        this.server = server;
        this.configuration = configuration;
        this.repository = repository;
        this.tasks = tasks;
        this.owners = owners;
        this.service = service;
        this.fragments = fragments;
        this.menus = menus;
        this.displays = displays;
        this.onReload = onReload;
        this.logger = logger;
    }

    public LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("pet")
                .requires(source -> source.getSender().hasPermission(USE) || source.getSender().hasPermission(ADMIN))
                .executes(asPlayer(menus::openMain))
                .then(playerOnly("menu").executes(asPlayer(menus::openPet)))
                .then(playerOnly("unlock").executes(asPlayer(menus::openUnlock)))
                .then(playerOnly("summon").then(pet().executes(this::summon)))
                .then(playerOnly("dismiss").executes(asPlayer(service::dismiss)))
                .then(playerOnly("sit").executes(asPlayer(service::toggleSitting)))
                .then(playerOnly("ride").executes(asPlayer(service::ride)))
                .then(playerOnly("rename")
                        .executes(asPlayer(player -> service.rename(player, null)))
                        .then(Commands.argument(NAME, StringArgumentType.greedyString()).executes(context -> {
                            String name = StringArgumentType.getString(context, NAME);
                            return asPlayer(player -> service.rename(player, name)).run(context);
                        })))
                .then(fragmentCommands())
                .then(admin("grant").then(player().then(pet().executes(this::grant))))
                .then(admin("revoke").then(player().then(pet().executes(this::revoke))))
                .then(admin("level").then(player().then(pet().then(
                        Commands.argument(LEVEL, IntegerArgumentType.integer(1)).executes(this::setLevel)))))
                .then(Commands.literal("help").executes(this::help))
                .then(admin("list").executes(this::list))
                .then(admin("despawn").then(player().executes(this::despawn)))
                .then(admin("open").then(player().executes(this::open)))
                .then(admin("display").then(pet().executes(this::display)))
                .then(admin("cleardisplays").executes(this::clearDisplays))
                .then(admin("reload").executes(this::reload))
                .build();
    }

    private LiteralArgumentBuilder<CommandSourceStack> fragmentCommands() {
        return Commands.literal("fragments")
                .executes(asPlayer(player -> {
                    OwnerData data = service.dataOf(player);
                    if (data != null) {
                        configuration.messages().send(player, MessageKey.FRAGMENTS_TITLE);
                        listFragments(player, data);
                    }
                }))
                .then(admin("view").then(player().executes(this::view)))
                .then(admin("give").then(player().then(fragment().then(amount(1).executes(context ->
                        changeBalance(context, (data, type) -> repository.addFragments(
                                data.id(), type, amountOf(context), reason(context))))))))
                .then(admin("take").then(player().then(fragment().then(amount(1).executes(context ->
                        changeBalance(context, (data, type) -> repository.addFragments(
                                data.id(), type, -amountOf(context), reason(context))))))))
                .then(admin("set").then(player().then(fragment().then(amount(0).executes(context ->
                        changeBalance(context, (data, type) -> repository.setFragments(
                                data.id(), type, amountOf(context), reason(context))))))))
                .then(admin("item").then(player().then(fragment().then(
                        Commands.argument(AMOUNT, IntegerArgumentType.integer(1, MAX_ITEMS))
                                .executes(this::giveItems)))));
    }

    private int help(CommandContext<CommandSourceStack> context) {
        send(context, MessageKey.HELP_HEADER);
        send(context, MessageKey.HELP_PLAYER);
        if (context.getSource().getSender().hasPermission(ADMIN)) {
            send(context, MessageKey.HELP_ADMIN);
        }
        send(context, MessageKey.HELP_FOOTER);
        return Command.SINGLE_SUCCESS;
    }

    private int summon(CommandContext<CommandSourceStack> context) {
        PetType type = petOf(context);
        if (type == null) {
            return 0;
        }
        if (context.getSource().getSender() instanceof Player player) {
            service.summon(player, type);
        }
        return Command.SINGLE_SUCCESS;
    }

    private int grant(CommandContext<CommandSourceStack> context) {
        PetType type = petOf(context);
        return type == null ? 0 : change(context, data -> repository.grant(data.id(), type.id()),
                data -> send(context, MessageKey.ADMIN_PET_GRANTED,
                        text("player", data.name()), component("pet", Messages.format(type.name()))));
    }

    private int revoke(CommandContext<CommandSourceStack> context) {
        // Takes the raw text, so pets that are no longer in the folder can be removed too.
        String pet = StringArgumentType.getString(context, PET);
        return change(context, data -> repository.revoke(data.id(), pet),
                data -> send(context, MessageKey.ADMIN_PET_REVOKED, text("player", data.name()), text("pet", pet)));
    }

    private int setLevel(CommandContext<CommandSourceStack> context) {
        PetType type = petOf(context);
        if (type == null) {
            return 0;
        }
        int level = Math.min(IntegerArgumentType.getInteger(context, LEVEL), type.maxLevel());
        return change(context, data -> repository.setLevel(data.id(), type.id(), level), data -> {
            if (data.pets().containsKey(type.id())) {
                send(context, MessageKey.ADMIN_LEVEL_SET, text("player", data.name()),
                        component("pet", Messages.format(type.name())), text("level", level));
            } else {
                send(context, MessageKey.ERROR_NOT_OWNED);
            }
        });
    }

    private int view(CommandContext<CommandSourceStack> context) {
        return change(context, data -> data, data -> {
            CommandSender sender = context.getSource().getSender();
            send(context, MessageKey.ADMIN_VIEW_TITLE, text("player", data.name()));
            listFragments(sender, data);
            data.pets().values().forEach(owned -> {
                PetType type = configuration.catalog().pets().get(owned.pet());
                send(context, MessageKey.ADMIN_VIEW_PET,
                        type == null ? text("pet", owned.pet()) : component("pet", ActivePets.displayName(type, owned)),
                        text("level", owned.level()));
            });
        });
    }

    private void listFragments(CommandSender sender, OwnerData data) {
        Collection<FragmentType> types = configuration.catalog().fragments().values();
        boolean any = false;
        for (FragmentType type : types) {
            if (data.fragments(type.id()) > 0) {
                any = true;
                configuration.messages().send(sender, MessageKey.FRAGMENTS_LINE,
                        component("fragment", Messages.format(type.name())),
                        text("amount", data.fragments(type.id())));
            }
        }
        if (!any) {
            configuration.messages().send(sender, MessageKey.FRAGMENTS_EMPTY);
        }
    }

    private int changeBalance(
            CommandContext<CommandSourceStack> context, BiFunction<OwnerData, String, OwnerData> work) {
        FragmentType type = fragmentOf(context);
        return type == null ? 0 : change(context, data -> work.apply(data, type.id()), data -> {
            logger.info("{} changed the {} fragments of {} to {}", context.getSource().getSender().getName(),
                    type.id(), data.name(), data.fragments(type.id()));
            send(context, MessageKey.ADMIN_BALANCE_SET, text("player", data.name()),
                    component("fragment", Messages.format(type.name())), text("amount", data.fragments(type.id())));
        });
    }

    private int list(CommandContext<CommandSourceStack> context) {
        Collection<PetType> types = configuration.catalog().pets().values();
        send(context, MessageKey.ADMIN_LIST_TITLE, text("count", types.size()));
        types.forEach(type -> send(context, MessageKey.ADMIN_LIST_LINE,
                text("id", type.id()), component("pet", Messages.format(type.name()))));
        return Command.SINGLE_SUCCESS;
    }

    private int despawn(CommandContext<CommandSourceStack> context) {
        return change(context, data -> repository.setActive(data.id(), null),
                data -> send(context, MessageKey.ADMIN_DISMISSED, text("player", data.name())));
    }

    private int open(CommandContext<CommandSourceStack> context) {
        Player player = onlinePlayer(context);
        if (player == null) {
            return 0;
        }
        menus.openMain(player);
        send(context, MessageKey.ADMIN_OPENED, text("player", player.getName()));
        return Command.SINGLE_SUCCESS;
    }

    private int display(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        PetType type = petOf(context);
        if (type == null) {
            return 0;
        }
        return asPlayer(player -> send(context, displays.create(player.getLocation(), type)
                        ? MessageKey.ADMIN_DISPLAYED
                        : MessageKey.ADMIN_NO_MODEL,
                component("pet", Messages.format(type.name())))).run(context);
    }

    private int clearDisplays(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        return asPlayer(player -> send(context, MessageKey.ADMIN_DISPLAYS_CLEARED,
                text("count", displays.removeNear(player, DISPLAY_RADIUS)))).run(context);
    }

    private @Nullable Player onlinePlayer(CommandContext<CommandSourceStack> context) {
        String name = StringArgumentType.getString(context, PLAYER);
        Player player = server.getPlayerExact(name);
        if (player == null) {
            send(context, MessageKey.ERROR_NO_SUCH_PLAYER, text("player", name));
        }
        return player;
    }

    private int giveItems(CommandContext<CommandSourceStack> context) {
        FragmentType type = fragmentOf(context);
        Player player = type == null ? null : onlinePlayer(context);
        if (type == null || player == null) {
            return 0;
        }
        fragments.giveItems(player, type, amountOf(context));
        send(context, MessageKey.ADMIN_ITEMS_GIVEN, text("player", player.getName()),
                component("fragment", Messages.format(type.name())), text("amount", amountOf(context)));
        return Command.SINGLE_SUCCESS;
    }

    private int reload(CommandContext<CommandSourceStack> context) {
        boolean complete = configuration.reload();
        onReload.run();
        send(context, complete ? MessageKey.ADMIN_RELOADED : MessageKey.ADMIN_RELOAD_FAILED);
        return complete ? Command.SINGLE_SUCCESS : 0;
    }

    /** Finds someone online or not, changes their data and shows the result. */
    private int change(
            CommandContext<CommandSourceStack> context,
            UnaryOperator<OwnerData> work,
            Consumer<OwnerData> then) {
        String name = StringArgumentType.getString(context, PLAYER);
        CommandSender sender = context.getSource().getSender();
        tasks.<Optional<OwnerData>>query(sender, () -> repository.findByName(name).map(work), found -> {
            if (found.isEmpty()) {
                send(context, MessageKey.ERROR_NO_SUCH_PLAYER, text("player", name));
            } else {
                owners.update(found.get());
                then.accept(found.get());
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    private @Nullable PetType petOf(CommandContext<CommandSourceStack> context) {
        String id = StringArgumentType.getString(context, PET).toLowerCase(Locale.ROOT);
        PetType type = configuration.catalog().pets().get(id);
        if (type == null) {
            send(context, MessageKey.ERROR_NO_SUCH_PET, text("pet", id));
        }
        return type;
    }

    private @Nullable FragmentType fragmentOf(CommandContext<CommandSourceStack> context) {
        String id = StringArgumentType.getString(context, TYPE).toLowerCase(Locale.ROOT);
        FragmentType type = configuration.catalog().fragments().get(id);
        if (type == null) {
            send(context, MessageKey.ERROR_NO_SUCH_FRAGMENT, text("fragment", id));
        }
        return type;
    }

    private static int amountOf(CommandContext<CommandSourceStack> context) {
        return IntegerArgumentType.getInteger(context, AMOUNT);
    }

    private static String reason(CommandContext<CommandSourceStack> context) {
        return "command by " + context.getSource().getSender().getName();
    }

    private void send(CommandContext<CommandSourceStack> context, MessageKey key, TagResolver... values) {
        configuration.messages().send(context.getSource().getSender(), key, values);
    }

    private static Command<CommandSourceStack> asPlayer(Consumer<Player> action) {
        return context -> {
            if (context.getSource().getSender() instanceof Player player) {
                action.accept(player);
                return Command.SINGLE_SUCCESS;
            }
            context.getSource().getSender().sendPlainMessage("Only players can do that.");
            return 0;
        };
    }

    private static LiteralArgumentBuilder<CommandSourceStack> playerOnly(String name) {
        return Commands.literal(name)
                .requires(source -> source.getSender() instanceof Player player && player.hasPermission(USE));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> admin(String name) {
        return Commands.literal(name).requires(source -> source.getSender().hasPermission(ADMIN));
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> player() {
        return word(PLAYER, suggest(add ->
                server.getOnlinePlayers().forEach(player -> add.accept(player.getName()))));
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> pet() {
        return word(PET, suggest(add -> configuration.catalog().pets().keySet().forEach(add)));
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> fragment() {
        return word(TYPE, suggest(add -> configuration.catalog().fragments().keySet().forEach(add)));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Integer> amount(int min) {
        return Commands.argument(AMOUNT, IntegerArgumentType.integer(min, PetRepository.MAX_FRAGMENTS));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> word(
            String name, SuggestionProvider<CommandSourceStack> suggestions) {
        return Commands.argument(name, StringArgumentType.word()).suggests(suggestions);
    }

    private static SuggestionProvider<CommandSourceStack> suggest(
            Consumer<Consumer<String>> source) {
        return (context, builder) -> {
            String typed = builder.getRemainingLowerCase();
            source.accept(option -> {
                if (option.toLowerCase(Locale.ROOT).startsWith(typed)) {
                    builder.suggest(option);
                }
            });
            return builder.buildFuture();
        };
    }
}
