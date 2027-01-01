package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.anvil.Biomes;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import org.bukkit.Chunk;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the blocks and biomes of loaded chunks straight from the server's memory, from any thread and without changing anything.
 * Bukkit has nothing like it: no event tells about blocks that commands or plugins place, and copying chunks takes the
 * main thread's time. This is the only class that depends on the insides of the server. When these are others than it
 * knows, {@link #find} says so, and {@link EventWatch} does the work instead.
 */
final class ServerSections {

    private static final String CHUNK = "net.minecraft.world.level.chunk.";
    private static final long MIX = 0x9e3779b97f4a7c15L;

    /**
     * What a section holds.
     *
     * @param kinds the server's own objects, in the order in which they are met
     * @param data  as in the files; null when there is only one kind
     */
    record Packed(@NotNull List<?> kinds, long @Nullable [] data) {
    }

    private final Object full;
    private final MethodHandle handle;
    private final MethodHandle isUnsaved;
    private final MethodHandle sections;
    private final MethodHandle lowest;
    private final MethodHandle states;
    private final MethodHandle biomes;
    private final MethodHandle nameOfBiome;
    private final MethodHandle copy;
    private final MethodHandle strategy;
    private final MethodHandle pack;
    private final MethodHandle kinds;
    private final MethodHandle places;
    private final MethodHandle data;
    private final MethodHandle storage;
    private final MethodHandle raw;

    private ServerSections(@NotNull Class<?> bukkitChunk) throws ReflectiveOperationException {
        ClassLoader server = bukkitChunk.getClassLoader();
        Class<?> status = Class.forName(CHUNK + "status.ChunkStatus", true, server);
        Class<?> chunk = Class.forName(CHUNK + "ChunkAccess", true, server);
        Class<?> section = Class.forName(CHUNK + "LevelChunkSection", true, server);
        Class<?> container = Class.forName(CHUNK + "PalettedContainer", true, server);
        Class<?> content = Class.forName(CHUNK + "PalettedContainer$Data", true, server);
        Class<?> strategies = Class.forName(CHUNK + "Strategy", true, server);
        Class<?> packed = Class.forName(CHUNK + "PalettedContainerRO$PackedData", true, server);
        Class<?> bits = Class.forName("net.minecraft.util.BitStorage", true, server);
        this.full = status.getField("FULL").get(null);
        this.handle = method(bukkitChunk, "getHandle", Object.class, status);
        // On Folia isUnsaved() asks for the clock of the region, which only its own thread has. The mark itself can be read from any
        Field unsaved = chunk.getDeclaredField("unsaved");
        unsaved.setAccessible(true);
        this.isUnsaved = MethodHandles.lookup().unreflectGetter(unsaved).asType(MethodType.methodType(boolean.class, Object.class));
        this.sections = method(chunk, "getSections", Object[].class);
        this.lowest = method(chunk, "getMinSectionY", int.class);
        this.states = method(section, "getStates", Object.class);
        this.biomes = method(section, "getBiomes", Object.class);
        this.nameOfBiome = method(Class.forName("net.minecraft.core.Holder", true, server), "getRegisteredName", String.class);
        this.copy = method(container, "copy", Object.class);
        this.strategy = field(container, "strategy");
        this.pack = method(container, "pack", Object.class, strategies);
        this.kinds = method(packed, "paletteEntries", List.class);
        this.places = method(packed, "storage", Optional.class);
        this.data = field(container, "data");
        this.storage = method(content, "storage", Object.class);
        this.raw = method(bits, "getRaw", long[].class);
    }

    /** @throws ReflectiveOperationException when this server is built in another way */
    static @NotNull ServerSections find(@NotNull Class<?> bukkitChunk) throws ReflectiveOperationException {
        return new ServerSections(bukkitChunk);
    }

    private static @NotNull MethodHandle method(@NotNull Class<?> owner, @NotNull String name, @NotNull Class<?> gives,
                                                @NotNull Class<?> @NotNull ... takes) throws ReflectiveOperationException {
        Method method = owner.getMethod(name, takes);
        MethodType type = MethodType.methodType(gives, Object.class);
        for (Class<?> taken : takes) {
            type = type.appendParameterTypes(taken.isPrimitive() ? taken : Object.class);
        }
        return MethodHandles.publicLookup().unreflect(method).asType(type);
    }

    private static @NotNull MethodHandle field(@NotNull Class<?> owner, @NotNull String name)
            throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        // Minecraft 26.2 hides one that later versions show
        field.setAccessible(true);
        return MethodHandles.lookup().unreflectGetter(field)
                .asType(MethodType.methodType(Object.class, Object.class));
    }

    /** The server's own chunk, which can be asked from any thread afterwards. */
    @NotNull Object open(@NotNull Chunk chunk) {
        try {
            return (Object) this.handle.invokeExact((Object) chunk, this.full);
        } catch (Throwable ex) {
            throw failed(ex);
        }
    }

    /** Whether anything in the chunk is different from its file. Whoever changes a block has to say so. */
    boolean isUnsaved(@NotNull Object chunk) {
        try {
            return (boolean) this.isUnsaved.invokeExact(chunk);
        } catch (Throwable ex) {
            throw failed(ex);
        }
    }

    @NotNull Object @NotNull [] sections(@NotNull Object chunk) {
        try {
            return (Object[]) this.sections.invokeExact(chunk);
        } catch (Throwable ex) {
            throw failed(ex);
        }
    }

    /** Which section stands first, counted in sections. */
    int lowest(@NotNull Object chunk) {
        try {
            return (int) this.lowest.invokeExact(chunk);
        } catch (Throwable ex) {
            throw failed(ex);
        }
    }

    /**
     * Becomes another number when a block or a biome in the section does. The list of kinds only ever grows, and one that is made
     * anew comes with a new object, so that object can stand for the list. Four sums side by side are faster than one.
     */
    long sum(@NotNull Object section) {
        try {
            return mix(sumOf((Object) this.states.invokeExact(section)), sumOf((Object) this.biomes.invokeExact(section)));
        } catch (Throwable ex) {
            throw failed(ex);
        }
    }

    private long sumOf(@NotNull Object container) {
        try {
            Object content = (Object) this.data.invokeExact(container);
            long[] raw = (long[]) this.raw.invokeExact((Object) this.storage.invokeExact(content));
            long a = System.identityHashCode(content);
            long b = 1;
            long c = 2;
            long d = 3;
            int whole = raw.length & -4;
            for (int i = 0; i < whole; i += 4) {
                a = mix(a, raw[i]);
                b = mix(b, raw[i + 1]);
                c = mix(c, raw[i + 2]);
                d = mix(d, raw[i + 3]);
            }
            for (int i = whole; i < raw.length; i++) {
                a = mix(a, raw[i]);
            }
            return mix(mix(mix(a, b), c), d);
        } catch (Throwable ex) {
            throw failed(ex);
        }
    }

    private static long mix(long sum, long next) {
        long mixed = (sum ^ next) * MIX;
        return mixed ^ mixed >>> 32;
    }

    /** The blocks of a section in the same form as the server would save them. */
    @NotNull Packed pack(@NotNull Object section) {
        try {
            return packed((Object) this.states.invokeExact(section));
        } catch (Throwable ex) {
            throw failed(ex);
        }
    }

    /** The same for its biomes, with their names. */
    @NotNull Biomes biomes(@NotNull Object section) {
        try {
            Packed packed = packed((Object) this.biomes.invokeExact(section));
            String[] names = new String[packed.kinds.size()];
            for (int i = 0; i < names.length; i++) {
                names[i] = (String) this.nameOfBiome.invokeExact((Object) packed.kinds.get(i));
            }
            return new Biomes(names, packed.data);
        } catch (Throwable ex) {
            throw failed(ex);
        }
    }

    private @NotNull Packed packed(@NotNull Object container) {
        try {
            // From a copy, so that the server never has to wait to place a block
            Object copy = (Object) this.copy.invokeExact(container);
            Object packed = (Object) this.pack.invokeExact(copy, (Object) this.strategy.invokeExact(copy));
            Optional<?> places = (Optional<?>) this.places.invokeExact(packed);
            return new Packed((List<?>) this.kinds.invokeExact(packed),
                    places.isEmpty() ? null : ((LongStream) places.get()).toArray());
        } catch (Throwable ex) {
            throw failed(ex);
        }
    }

    /** Most likely a block was placed in just this moment: whoever gets this tries again a little later. */
    private static @NotNull RuntimeException failed(@NotNull Throwable ex) {
        if (ex instanceof Error error) {
            throw error;
        }
        return new IllegalStateException("Could not read a chunk in the server's memory", ex);
    }
}
