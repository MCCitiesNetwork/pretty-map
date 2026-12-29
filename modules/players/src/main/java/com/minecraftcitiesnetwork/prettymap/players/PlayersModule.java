package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleCommandRegistrar;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleCommandRoot;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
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
import org.jetbrains.annotations.Nullable;

/** Shows players on the map, and lets them stay off it. */
public final class PlayersModule extends SimplePluginModule<PrettyMapPlugin> {

    private static final String HIDE = "prettymap.hide";
    /** Pages add a number that is another one every day, as they keep each picture for good and packs may change. */
    private static final String ELYTRA = "elytra-";

    private ModuleSettings<PlayerSettings> settings;
    private PlayerMap shown;

    public PlayersModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = new ModuleSettings<>(plugin.settingsOf("players", PlayersModule.class), PlayerSettings::read);
        PlayerMap map = new PlayerMap(plugin, dataFolder.resolve("faces"), this.settings::now);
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
        if (permissions.getPermission(PlayerRules.SHOWN) == null) {
            permissions.addPermission(new Permission(PlayerRules.SHOWN, "Players without it are never on the web map, whatever they choose",
                    PermissionDefault.TRUE));
        }
    }

    @Override
    public void declareCommands(@NotNull ModuleCommandRoot root, @NotNull ModuleCommandRegistrar registrar) {
        root.then(command("hide", player -> {
            new MapChoices(plugin()).choose(player, Share.HIDDEN);
            player.sendMessage(Component.text("You are off the web map until you use /prettymap show."));
        }));
        root.then(command("show", player -> show(player, Share.FULL)).then(command("pin", player -> show(player, Share.PIN))));
    }

    private void show(@NotNull Player player, @NotNull Share wanted) {
        PlayerRules rules = new PlayerRules(new MapChoices(plugin()), this.settings::now);
        rules.choices().choose(player, wanted);
        player.sendMessage(Component.text(answer(wanted, rules.allowed(player), rules.whyHidden(player))));
    }

    /** What to tell somebody who wants to be shown. @param why they are not, as the end of a sentence, or null */
    static @NotNull String answer(@NotNull Share wanted, @NotNull Share allowed, @Nullable String why) {
        if (why != null) {
            return "Your choice is kept, but the web map does not show you " + why + ".";
        }
        if (allowed == Share.FULL) {
            return "You are on the web map, also when you fly, glide or ride. To be only a pin, use /prettymap show pin.";
        }
        String pin = "It does not show your height, which way you look or what you do.";
        return wanted == Share.PIN ? "You are only a pin on the web map. " + pin
                : "You are on the web map as a pin, as everybody on this server. " + pin;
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
        // Whoever looks where players are asks for the settings each time
        return this.settings.readAgain(work -> scheduler.runTaskAsynchronously(plugin, work),
                scheduler.getMainThreadExecutor(plugin), now -> { });
    }

    @Override
    public void shutdown(@NotNull PrettyMapPlugin plugin) {
        plugin.removePart(PlayerNews.PART);
        plugin.getServer().getPluginManager().removePermission(HIDE);
        plugin.getServer().getPluginManager().removePermission(PlayerRules.SHOWN);
        this.shown.close();
        super.shutdown(plugin);
    }
}
