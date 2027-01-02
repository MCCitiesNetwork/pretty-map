package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.shape.Climate;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.block.Biome;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Asks the server how it is in its biomes, also in those of data packs and plugins. Bukkit does not tell their colours. */
public final class ServerBiomes {

    private ServerBiomes() {
    }

    /**
     * Any thread may ask: the list never changes while the server runs.
     *
     * @return by their names. Empty when this server is built in another way: the game's own biomes are known without it
     */
    public static @NotNull Map<String, Climate> read(@NotNull Logger logger) {
        Map<String, Climate> all = new HashMap<>();
        try {
            Class<?> server = Class.forName(Bukkit.getServer().getClass().getPackageName() + ".block.CraftBiome", true,
                    Bukkit.getServer().getClass().getClassLoader());
            for (Biome biome : RegistryAccess.registryAccess().getRegistry(RegistryKey.BIOME)) {
                Object holder = server.getMethod("bukkitToMinecraftHolder", Biome.class).invoke(null, biome);
                all.put((String) ask(holder, "getRegisteredName"), climate(ask(holder, "value")));
            }
            return all;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            logger.log(Level.INFO, "Biomes of data packs will look like plains, because this server version stores its"
                    + " biomes differently.", ex);
            return Map.of();
        }
    }

    private static @NotNull Climate climate(@NotNull Object biome) throws ReflectiveOperationException {
        Object climate = biome.getClass().getField("climateSettings").get(biome);
        Object effects = ask(biome, "getSpecialEffects");
        return new Climate((float) ask(climate, "temperature"), (float) ask(climate, "downfall"),
                colour(ask(effects, "grassColorOverride")), colour(ask(effects, "foliageColorOverride")),
                (int) ask(effects, "waterColor") & 0xffffff,
                (String) ask(ask(effects, "grassColorModifier"), "getSerializedName"));
    }

    private static @Nullable Integer colour(@NotNull Object colour) {
        return ((Optional<?>) colour).map(own -> (int) own & 0xffffff).orElse(null);
    }

    private static @NotNull Object ask(@NotNull Object whom, @NotNull String question) throws ReflectiveOperationException {
        return whom.getClass().getMethod(question).invoke(whom);
    }
}
