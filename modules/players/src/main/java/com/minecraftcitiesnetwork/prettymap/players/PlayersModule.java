package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleCommandRegistrar;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleCommandRoot;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import com.minecraftcitiesnetwork.prettymap.web.PagePart;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/** Shows players on the map, and lets them stay off it. */
public final class PlayersModule extends SimplePluginModule<PrettyMapPlugin> {

    private static final String HIDE = "prettymap.hide";
    /** Pages add a number that is another one every day, as they keep each picture for good and packs may change. */
    private static final String ELYTRA = "elytra-";

    private volatile boolean hasFaces;
    private PlayerMap shown;

    public PlayersModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.hasFaces = read(plugin);
        PlayerMap map = new PlayerMap(plugin, dataFolder.resolve("faces"), () -> this.hasFaces);
        try {
            plugin.addPart(new PagePart(PlayerNews.PART, PlayersModule.class,
                    key -> key.startsWith(ELYTRA) ? plugin.texture("entity/equipment/wings/elytra") : map.face(key)), map::open);
        } catch (IOException ex) {
            map.close();
            throw new UncheckedIOException("Could not add players to the page", ex);
        } catch (RuntimeException ex) {
            map.close();
            throw ex;
        }
        this.shown = map;
        PluginManager permissions = plugin.getServer().getPluginManager();
        if (permissions.getPermission(HIDE) == null) {
            permissions.addPermission(new Permission(HIDE, "Allows players to choose how much the web map shows of them,"
                    + " with /prettymap hide and show", PermissionDefault.TRUE));
        }
    }

    @Override
    public void declareCommands(@NotNull ModuleCommandRoot root, @NotNull ModuleCommandRegistrar registrar) {
        root.then(command("hide", player -> {
            new MapChoices(plugin()).hide(player);
            player.sendMessage(Component.text("You are off the web map until you use /prettymap show."));
        }));
        root.then(command("show", player -> {
            new MapChoices(plugin()).showAll(player);
            player.sendMessage(Component.text("You are on the web map, also when you fly, glide or ride. To be only a pin,"
                    + " use /prettymap show pin."));
        }).then(command("pin", player -> {
            new MapChoices(plugin()).showPin(player);
            player.sendMessage(Component.text("You are only a pin on the web map. It does not show your height, which way you"
                    + " look or what you do."));
        })));
    }

    private static @NotNull LiteralArgumentBuilder<CommandSourceStack> command(@NotNull String name,
                                                                               @NotNull Consumer<Player> work) {
        return Commands.literal(name)
                .requires(source -> source.getSender() instanceof Player player && player.hasPermission(HIDE))
                .executes(context -> {
                    work.accept((Player) context.getSource().getSender());
                    return 1;
                });
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull PrettyMapPlugin plugin) {
        BukkitScheduler scheduler = plugin.getServer().getScheduler();
        return CompletableFuture.runAsync(() -> this.hasFaces = read(plugin),
                work -> scheduler.runTaskAsynchronously(plugin, work));
    }

    private static boolean read(@NotNull PrettyMapPlugin plugin) {
        try {
            return plugin.settingsOf("players", PlayersModule.class).read().node("faces").getBoolean(true);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the settings of the module players", ex);
        }
    }

    @Override
    public void shutdown(@NotNull PrettyMapPlugin plugin) {
        plugin.removePart(PlayerNews.PART);
        plugin.getServer().getPluginManager().removePermission(HIDE);
        this.shown.close();
        super.shutdown(plugin);
    }
}
