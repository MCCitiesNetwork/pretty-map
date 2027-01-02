package com.minecraftcitiesnetwork.prettymap;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.LoadedModule;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleLifecycleManager;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleLoader;
import com.minecraftcitiesnetwork.prettymap.command.PrettyMapCommand;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/** The jars in plugins/PrettyMap/modules, which show things of other plugins. Main thread only. */
final class Modules {

    private final PrettyMapPlugin plugin;
    private final Path folder;
    private final ModuleLifecycleManager<PrettyMapPlugin> manager;
    private final List<String> loaded = new ArrayList<>();

    Modules(@NotNull PrettyMapPlugin plugin) {
        this.plugin = plugin;
        this.folder = plugin.folder().modules();
        this.manager = new ModuleLifecycleManager<>(plugin, new ModuleLoader(this.folder) {

            /** The library wants to give each module a folder beside the jars. What it makes there belongs to all else that is generated. */
            @Override
            public <T extends Plugin> @NotNull List<LoadedModule<T>> loadModulesFromDisk(@NotNull String pluginClass, @NotNull Logger logger)
                    throws IOException {
                return super.<T>loadModulesFromDisk(pluginClass, logger).stream().map(module -> new LoadedModule<>(module.manifest(),
                        module.module(), plugin.folder().generatedBy(module.manifest().moduleName()), module.classLoader())).toList();
            }
        });
    }

    /** Reads the jars, so that their commands are there whenever the map starts. */
    void load() {
        try {
            Files.createDirectories(this.folder);
            this.manager.load().forEach(module -> this.loaded.add(module.manifest().moduleName()));
        } catch (IOException | LinkageError ex) {
            // The map is worth more than what a module adds to it
            this.plugin.getLogger().log(Level.SEVERE, "Could not load the modules.", ex);
        }
    }

    /** Whether each one runs, by their names. */
    @NotNull Map<String, Boolean> states() {
        Set<String> active = this.manager.getActiveModules().keySet();
        return this.loaded.stream().distinct().collect(Collectors.toMap(Function.identity(), active::contains));
    }

    /** Starts them in the server's next tick: after their commands, and after all plugins. */
    void start() {
        this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            try {
                this.manager.initializeLoaded();
            } catch (LinkageError ex) {
                this.plugin.getLogger().log(Level.SEVERE, "Could not start the modules.", ex);
            }
        });
    }

    /** Adds what modules have for the command. */
    void addCommands(@NotNull Commands registrar, @NotNull LiteralArgumentBuilder<CommandSourceStack> root) {
        this.manager.declareCommands(registrar, root, (source, name) -> PrettyMapCommand.tell(source.getSender(),
                Component.text("The module " + name + " is not running. See the server log.")));
    }

    /** @param answer hears how it went for each module that has settings, on the main thread */
    void reload(@NotNull Consumer<String> answer) {
        for (LoadedModule<PrettyMapPlugin> module : this.manager.getActiveModules().values()) {
            if (!module.manifest().reloadable()) {
                continue;
            }
            String name = module.manifest().moduleName();
            this.manager.reloadAsync(name).whenCompleteAsync((nothing, problem) -> {
                if (problem == null) {
                    answer.accept("Reloaded the module " + name + ".");
                } else {
                    this.plugin.getLogger().log(Level.WARNING, "Could not reload the module " + name + ".", problem);
                    answer.accept(ModuleSettings.explain(name, problem));
                }
            }, this.plugin.getServer().getScheduler().getMainThreadExecutor(this.plugin));
        }
    }

    void stop() {
        this.manager.stop();
    }
}
