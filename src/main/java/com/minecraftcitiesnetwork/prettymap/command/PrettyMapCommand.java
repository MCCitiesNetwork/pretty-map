package com.minecraftcitiesnetwork.prettymap.command;

import com.minecraftcitiesnetwork.prettymap.PrettyMap;
import com.minecraftcitiesnetwork.prettymap.build.MapWorker;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.build.Progress;
import com.minecraftcitiesnetwork.prettymap.settings.ServerSettings;
import com.minecraftcitiesnetwork.prettymap.web.WebAddress;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** /prettymap: a link to the map, and looking after it. Modules add more to it. */
public final class PrettyMapCommand {

    public static final String PERMISSION = "prettymap.admin";
    private static final String USE = "prettymap.use";
    private static final String HERE = "prettymap.here";
    private static final String MODERATE = "prettymap.moderate";
    private static final String ACCEPT = "/prettymap accept";
    private static final String LINK = "/prettymap link ";
    private static final String RELOAD = "/prettymap reload";
    private static final String PREFIX = "[PrettyMap] ";
    /** So many blocks from the ground the map opens at the place of a player, seen from above. */
    private static final int DISTANCE = 300;

    private final MapOwner owner;

    public PrettyMapCommand(@NotNull MapOwner owner) {
        this.owner = owner;
    }

    public @NotNull LiteralArgumentBuilder<CommandSourceStack> root() {
        return Commands.literal("prettymap")
                .executes(context -> {
                    say(context.getSource(), context.getSource().getSender().hasPermission(USE) ? open(context.getSource()) : said("not-allowed"));
                    return sayWhatChanged(context.getSource());
                })
                .then(Commands.literal("here").requires(source -> source.getSender() instanceof Player player && player.hasPermission(HERE))
                        .executes(context -> say(context.getSource(), here(context.getSource()))))
                .then(Commands.literal("accept").requires(PrettyMapCommand::isAdmin)
                        .executes(context -> accept(context.getSource())))
                .then(Commands.literal("link").requires(PrettyMapCommand::isAdmin)
                        .then(Commands.argument("address", StringArgumentType.greedyString())
                                .executes(context -> {
                                    this.owner.chooseLink(StringArgumentType.getString(context, "address"),
                                            text -> say(context.getSource(), text));
                                    return 1;
                                })))
                .then(Commands.literal("status").requires(PrettyMapCommand::isModerator)
                        .executes(context -> {
                            say(context.getSource(), status());
                            sayDiskUse(context.getSource());
                            return sayWhatChanged(context.getSource());
                        }))
                .then(Commands.literal("redraw").requires(PrettyMapCommand::isModerator)
                        .executes(context -> say(context.getSource(), redraw())))
                .then(Commands.literal("pause").requires(PrettyMapCommand::isModerator)
                        .executes(context -> pause(context.getSource(), true)))
                .then(Commands.literal("resume").requires(PrettyMapCommand::isModerator)
                        .executes(context -> pause(context.getSource(), false)))
                .then(Commands.literal("layers").requires(PrettyMapCommand::isModerator)
                        .executes(context -> say(context.getSource(), layers())))
                .then(Commands.literal("page").requires(PrettyMapCommand::isAdmin)
                        .executes(context -> say(context.getSource(), page()))
                        .then(Commands.argument("file", StringArgumentType.greedyString())
                                .suggests((context, builder) -> suggestFiles(builder))
                                .executes(context -> {
                                    this.owner.copyPageFile(StringArgumentType.getString(context, "file"),
                                            text -> say(context.getSource(), text));
                                    return 1;
                                })))
                .then(Commands.literal("reload").requires(PrettyMapCommand::isAdmin)
                        .executes(context -> {
                            this.owner.reload(text -> say(context.getSource(), text));
                            return 1;
                        }));
    }

    /**
     * Who may use nothing of the command does not see it either. Not a permission of the command as a whole, as that would
     * also take away what modules add to it. Comes after those.
     */
    public static void hideFromOthers(@NotNull LiteralArgumentBuilder<CommandSourceStack> root) {
        List<CommandNode<CommandSourceStack>> all = List.copyOf(root.getArguments());
        root.requires(source -> source.getSender().hasPermission(USE) || all.stream().anyMatch(command -> command.canUse(source)));
    }

    /** What an owner has to know before the map can start. */
    public static @NotNull Component askToAccept(int port) {
        return Component.text("The map needs Minecraft's textures, which belong to Mojang, so your server downloads its own copy."
                + " Anybody who can reach port " + port + " can see the map. To agree and start it, use ").append(toRun(ACCEPT));
    }

    /** Answers somebody. The console hears many plugins at once, and only what a plugin logs has its name in front by itself, so there each line gets it. */
    public static void tell(@NotNull CommandSender who, @NotNull Component text) {
        who.sendMessage(who instanceof Player ? text : Component.text(PREFIX)
                .append(text.replaceText(line -> line.matchLiteral("\n").replacement("\n" + PREFIX))));
    }

    private static @NotNull Component toRun(@NotNull String command) {
        return Component.text(command, NamedTextColor.AQUA, TextDecoration.UNDERLINED).clickEvent(ClickEvent.runCommand(command));
    }

    private int accept(@NotNull CommandSourceStack source) {
        if (this.owner.state() == MapOwner.State.NOT_ACCEPTED || this.owner.state() == MapOwner.State.FAILED) {
            say(source, "Starting the map. The first time, this can take a minute.");
            this.owner.accept(isRunning -> say(source, isRunning ? running().appendNewline().append(open(source)) : status()));
            return 1;
        }
        return say(source, status());
    }

    private @NotNull Component running() {
        PrettyMap map = this.owner.map();
        return map == null || map.port() < 0 ? status() : Component.text("The map is running. It is drawn from the middle outwards.");
    }

    private @NotNull Component said(@NotNull String name, @NotNull TagResolver... words) {
        return GameTexts.of(this.owner.settings().messages(), name, words);
    }

    private @NotNull Component open(@NotNull CommandSourceStack source) {
        String link = this.owner.settings().web().link();
        if (!link.isEmpty()) {
            return said("map", Placeholder.component("link", toOpen(link)));
        }
        if (!isAdmin(source)) {
            return said("no-link");
        }
        if (this.owner.state() != MapOwner.State.RUNNING) {
            return status();
        }
        String guess = source.getSender() instanceof Player player ? guess(player.getVirtualHost(), this.owner.settings().web().webAddress()) : null;
        if (guess == null) {
            return Component.text("Set the address of your map with " + LINK + "<address>.");
        }
        return said("map", Placeholder.component("link", toOpen(guess))).appendNewline()
                .append(Component.text("This address is a guess. If it opens, set it for players with "))
                .append(toRun(LINK + guess));
    }

    /** The address itself is what to click on, so that the console and people on a phone can read it as well. */
    private static @NotNull Component toOpen(@NotNull String link) {
        return Component.text(link, NamedTextColor.AQUA, TextDecoration.UNDERLINED).clickEvent(ClickEvent.openUrl(link));
    }

    /**
     * Where the map probably is, or null. With a certificate the name has to be the right one, and a map that only this
     * computer can reach has a web server in front.
     *
     * @param joined the address that the owner typed into the game
     */
    static @Nullable String guess(@Nullable InetSocketAddress joined, @NotNull WebAddress map) {
        if (joined == null || map.certificate() != null || map.host().equals("localhost") || map.host().startsWith("127.")) {
            return null;
        }
        String host = joined.getHostString().replaceFirst("\\.$", "");
        if (host.matches("[0-9a-fA-F:]*:[0-9a-fA-F:]*")) {
            host = "[" + host + "]";
        } else if (!host.matches("[A-Za-z0-9.-]+")) {
            return null;
        }
        return "http://" + host + ":" + map.port();
    }

    private @NotNull Component here(@NotNull CommandSourceStack source) {
        PrettyMap map = this.owner.map();
        String link = this.owner.settings().web().link();
        if (map == null || link.isEmpty() || !(source.getSender() instanceof Player player)) {
            return open(source);
        }
        Location at = player.getLocation();
        NamespacedKey key = at.getWorld().getKey();
        String world = MapWorld.idOf(key.getNamespace(), key.getKey());
        if (!map.shows(world, at.getBlockX(), at.getBlockZ())) {
            return said("not-here");
        }
        return said("map", Placeholder.component("link", toOpen(placeOn(link, world, at.getBlockX(), at.getBlockZ()))));
    }

    /** As readAddress in web/worlds.js reads it. */
    static @NotNull String placeOn(@NotNull String link, @NotNull String world, int x, int z) {
        return link.replaceFirst("[?#].*", "") + "?at=" + world + "/" + x + "," + z + "," + DISTANCE;
    }

    private static boolean isAdmin(@NotNull CommandSourceStack source) {
        return source.getSender().hasPermission(PERMISSION);
    }

    private static boolean isModerator(@NotNull CommandSourceStack source) {
        return source.getSender().hasPermission(MODERATE);
    }

    private static int say(@NotNull CommandSourceStack source, @NotNull Component text) {
        tell(source.getSender(), text);
        return 1;
    }

    private static int say(@NotNull CommandSourceStack source, @NotNull String text) {
        return say(source, Component.text(text));
    }

    /** Whoever changed a file and forgot the reload would look for a mistake elsewhere: the file says one thing and the map does another. */
    private int sayWhatChanged(@NotNull CommandSourceStack source) {
        if (isAdmin(source)) {
            this.owner.findChangedFiles(names -> {
                if (!names.isEmpty()) {
                    say(source, Component.text(String.join(", ", names) + " changed since the last start or reload. To apply that, use ").append(toRun(RELOAD)));
                }
            });
        }
        return 1;
    }

    private @NotNull Component redraw() {
        PrettyMap map = this.owner.map();
        if (map == null || map.worker().hasEnded()) {
            return status();
        }
        map.worker().redrawAll();
        return Component.text("Drawing the whole map again. The old one stays visible until then.");
    }

    private int pause(@NotNull CommandSourceStack source, boolean isPaused) {
        PrettyMap map = this.owner.map();
        if (map == null || map.worker().hasEnded()) {
            return say(source, status());
        }
        this.owner.pause(isPaused, text -> say(source, text));
        return 1;
    }

    /** The ids are for the settings of the page, and a click copies one. */
    private @NotNull Component layers() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.text("Layers of the map:"));
        this.owner.layers().forEach((id, name) -> lines.add(Component.text(id, NamedTextColor.AQUA)
                .clickEvent(ClickEvent.copyToClipboard(id)).append(Component.text("  " + name, NamedTextColor.WHITE))));
        return Component.join(JoinConfiguration.newlines(), lines);
    }

    private @NotNull CompletableFuture<Suggestions> suggestFiles(@NotNull SuggestionsBuilder builder) {
        PrettyMap map = this.owner.map();
        if (map != null) {
            map.server().pageFiles().stream().filter(name -> name.startsWith(builder.getRemainingLowerCase())).forEach(builder::suggest);
        }
        return builder.buildFuture();
    }

    /** Which files the owner has written for the page. */
    private @NotNull Component page() {
        PrettyMap map = this.owner.map();
        if (map == null) {
            return status();
        }
        List<String> about = map.aboutOwnFiles();
        return Component.text((about.isEmpty() ? "The page uses none of your files." : String.join("\n", about))
                + "\nTo change a file of the page, copy it with /prettymap page <file>.");
    }

    private @NotNull Component status() {
        PrettyMap map = this.owner.map();
        if (map != null) {
            return status(map);
        }
        return switch (this.owner.state()) {
            case NOT_ACCEPTED -> askToAccept(this.owner.settings().web().port());
            case FAILED -> Component.text("The map could not start. See the server log. To try again, use ").append(toRun(ACCEPT));
            default -> Component.text("The map is starting.");
        };
    }

    private @NotNull Component status(@NotNull PrettyMap map) {
        MapWorker worker = map.worker();
        ServerSettings server = this.owner.settings().server();
        String link = this.owner.settings().web().link();
        Progress progress = worker.progress();
        List<Component> lines = new ArrayList<>();
        lines.add(line("Version", this.owner.version()));
        lines.add(line("Drawing", Status.drawing(new Status.Drawing(worker.hasEnded(), worker.isPaused(), worker.isWaiting(), worker.isInTrouble(),
                worker.hasCounted(), worker.done(), worker.missed(), progress, server.corePercent(), server.pauseAboveMspt()))));
        progress.worlds().forEach(world -> lines.add(line(map.titleOf(world.id()), Status.world(world))));
        lines.add(line("Web server", Status.web(map.port(), map.pages(), map.visits())));
        lines.add(line("Link", "").append(link.isEmpty() ? Component.text("not set. Set it with " + LINK + "<address>") : toOpen(link)));
        Map<String, Boolean> modules = this.owner.modules();
        if (!modules.isEmpty()) {
            lines.add(line("Modules", Status.modules(modules)));
        }
        return Component.join(JoinConfiguration.newlines(), lines);
    }

    private static @NotNull Component line(@NotNull String name, @NotNull String text) {
        return Component.text().append(Component.text(name + ": ", NamedTextColor.GRAY)).append(Component.text(text)).build();
    }

    /** Comes a moment after the rest, as all folders of the map have to be read for it. */
    private void sayDiskUse(@NotNull CommandSourceStack source) {
        if (this.owner.map() != null) {
            this.owner.measure(bytes -> say(source, line("Disk", Status.disk(bytes))));
        }
    }
}
