package com.minecraftcitiesnetwork.prettymap.players;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Rail;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.ChestedHorse;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Llama;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.Strider;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.material.Colorable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds out what players ride. What this version of the game does not have is only known by its name. Main thread only. */
final class MountReader {

    private static final String CAMEL = "camel";
    private static final int TENTHS = 10;
    private static final int CIRCLE = 360;
    private static final int SLOPE = 45;
    private static final int QUARTER = 90;
    /** Boats and camels seat somebody alone elsewhere than the first of two. */
    private static final List<String> SHARED = List.of("boat", "raft", CAMEL, "sitting-camel");

    /** The number of the only seat beside a chest. */
    private static final int BEFORE_CHEST = 3;

    /** What it looks like takes longest to find out and seldom changes, so it is read again only every so many seconds. */
    private static final int LOOKS = 5;

    /** Without its place. */
    private record Seen(@NotNull String kind, @NotNull String look) {
    }

    private Map<Integer, Seen> before = Map.of();
    private Map<Integer, Seen> now = new HashMap<>();
    private int time;
    private int passed;

    /** Has to be called before each look at all mounts. @param seconds since the last one */
    void begin(int seconds) {
        this.before = this.now;
        this.now = new HashMap<>();
        this.time += seconds;
        this.passed = seconds;
    }

    /**
     * What a player sits on, or null when the map does not tell that. A mount tells who else sits on it: an empty seat in front of
     * somebody, or that it turns without them, means a rider whom nobody may know of. So all players on it have to show in full.
     *
     * @param isInFull whether the map shows all of this player
     */
    @Nullable Mount read(@NotNull Entity mount, @NotNull Predicate<UUID> isInFull) {
        if (mount.isInsideVehicle() || mount.isInvisible() || !mount.isVisibleByDefault() || !playersOn(mount).stream().allMatch(isInFull)
                || mount instanceof LivingEntity animal && !isOfUsualSize(animal)) {
            return null;
        }
        int id = mount.getEntityId();
        Seen seen = this.before.get(id);
        // Not all of them at once
        if (seen == null || (id + this.time) % LOOKS < this.passed) {
            seen = look(mount);
        }
        if (seen == null) {
            return null;
        }
        this.now.put(id, seen);
        String kind = seen.kind.equals(CAMEL) && mount.getPose() == Pose.SITTING ? "sitting-camel" : seen.kind;
        List<Entity> on = mount.getPassengers();
        int first = seen.look.startsWith("chest") ? BEFORE_CHEST : on.size() > 1 && SHARED.contains(kind) ? 1 : 0;
        List<Mount.Rider> riders = new ArrayList<>();
        for (int i = 0; i < on.size(); i++) {
            if (on.get(i) instanceof Player player) {
                riders.add(new Mount.Rider(player.getUniqueId(), first + i));
            }
        }
        Location at = mount.getLocation();
        Rail.Shape rail = kind.equals("minecart") ? railBelow(at) : null;
        return new Mount(id, kind, seen.look, tenths(at.getX()), tenths(at.getY()), tenths(at.getZ()),
                rail == null ? Math.floorMod(Math.round(at.getYaw()), CIRCLE) : turn(rail, at.getYaw()), rail == null ? 0 : tilt(rail), riders);
    }

    /** Also those who sit on each other. */
    static @NotNull Set<UUID> playersOn(@NotNull Entity mount) {
        Set<UUID> all = new HashSet<>();
        addPlayersOn(mount, all);
        return all;
    }

    private static void addPlayersOn(@NotNull Entity on, @NotNull Set<UUID> all) {
        for (Entity rider : on.getPassengers()) {
            if (rider instanceof Player) {
                all.add(rider.getUniqueId());
            }
            addPlayersOn(rider, all);
        }
    }

    /** Others would have their seats elsewhere. */
    private static boolean isOfUsualSize(@NotNull LivingEntity animal) {
        AttributeInstance size = animal.getAttribute(Attribute.SCALE);
        return (size == null || size.getValue() == 1) && (!(animal instanceof Ageable young) || young.isAdult());
    }

    private static @Nullable Seen look(@NotNull Entity mount) {
        String type = mount.getType().getKey().getKey();
        return switch (type) {
            case "happy_ghast" -> new Seen("happy-ghast", "ghast" + worn(mount, "harness", "_harness"));
            case "minecart" -> new Seen("minecart", "minecart");
            // Not by its class, which older versions do not have
            case "cushion" -> mount instanceof Colorable dyed && dyed.getColor() != null
                    ? new Seen("cushion", "cushion-" + word(dyed.getColor())) : null;
            case "pig" -> new Seen("pig", "pig-" + ((Pig) mount).getVariant().getKey().getKey().replace('_', '-') + saddle(mount, "pigsaddle"));
            case "strider" -> new Seen("strider", "strider-strider" + (((Strider) mount).isShivering() ? "-cold" : "")
                    + saddle(mount, "stridersaddle"));
            case "llama", "trader_llama" -> llama((Llama) mount, type);
            case "horse" -> horse((Horse) mount);
            case "donkey", "mule" -> new Seen(type, "donkey-" + type + (((ChestedHorse) mount).isCarryingChest() ? " chests-" + type : "")
                    + saddle(mount, "horsesaddle-" + type));
            case "skeleton_horse", "zombie_horse" -> new Seen(type.replace('_', '-'), "horse-" + type.replace("_horse", "") + armor(mount)
                    + saddle(mount, "horsesaddle-" + type.replace('_', '-')));
            case "camel", "camel_husk" -> new Seen(CAMEL, "camel-" + type.replace('_', '-')
                    + saddle(mount, "camelsaddle-" + type.replace('_', '-')));
            default -> boat(type);
        };
    }

    /** Every wood has a type of its own, also those that are still to come. */
    private static @Nullable Seen boat(@NotNull String type) {
        for (String kind : List.of("boat", "raft")) {
            String chest = "_chest_" + kind;
            if (type.endsWith(chest)) {
                return new Seen(kind, "chest" + kind + "-" + type.substring(0, type.length() - chest.length()).replace('_', '-'));
            }
            if (type.endsWith("_" + kind)) {
                return new Seen(kind, kind + "-" + type.substring(0, type.length() - kind.length() - 1).replace('_', '-'));
            }
        }
        return null;
    }

    private static @NotNull Seen llama(@NotNull Llama llama, @NotNull String type) {
        String colour = word(llama.getColor());
        String carpet = worn(llama, "carpet", "_carpet");
        return new Seen("llama", "llama-" + colour + (llama.isCarryingChest() ? " llamachests-" + colour : "")
                + (carpet.isEmpty() && type.equals("trader_llama") ? " carpet-trader-llama" : carpet));
    }

    private static @NotNull Seen horse(@NotNull Horse horse) {
        String marks = horse.getStyle() == Horse.Style.NONE ? "" : " marks-" + horse.getStyle().name().toLowerCase(Locale.ROOT).replace("_", "");
        return new Seen("horse", "horse-" + horse.getColor().name().toLowerCase(Locale.ROOT).replace("_", "") + marks + armor(horse)
                + saddle(horse, "horsesaddle-horse"));
    }

    private static @NotNull String armor(@NotNull Entity horse) {
        String armor = worn(horse, "armor", "_horse_armor").replace("golden", "gold");
        if (!armor.endsWith("-leather")) {
            return armor;
        }
        ItemStack item = item(horse, EquipmentSlot.BODY);
        Color dye = item != null && item.getItemMeta() instanceof LeatherArmorMeta meta ? meta.getColor() : null;
        return armor + (dye == null ? "" : String.format(Locale.ROOT, "#%06x", dye.asRGB())) + armor + "-overlay";
    }

    /** What its body wears, such as {@code " harness-red"}. Empty for anything whose name ends otherwise. */
    private static @NotNull String worn(@NotNull Entity by, @NotNull String as, @NotNull String end) {
        ItemStack item = item(by, EquipmentSlot.BODY);
        String name = item == null ? "" : item.getType().getKey().getKey();
        return name.endsWith(end) ? " " + as + "-" + name.substring(0, name.length() - end.length()).replace('_', '-') : "";
    }

    private static @NotNull String saddle(@NotNull Entity by, @NotNull String name) {
        ItemStack item = item(by, EquipmentSlot.SADDLE);
        return item != null && item.getType() == Material.SADDLE ? " " + name : "";
    }

    private static @Nullable ItemStack item(@NotNull Entity by, @NotNull EquipmentSlot slot) {
        EntityEquipment all = by instanceof LivingEntity living ? living.getEquipment() : null;
        return all == null ? null : all.getItem(slot);
    }

    private static @NotNull String word(@NotNull Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /** Carts on their way up already stand in the block above their rail. */
    private static @Nullable Rail.Shape railBelow(@NotNull Location at) {
        Block here = at.getBlock();
        for (Block block : List.of(here.getRelative(BlockFace.DOWN), here)) {
            if (block.getBlockData() instanceof Rail rail) {
                return rail.getShape();
            }
        }
        return null;
    }

    /** Along straight rails as they lie. What the cart says itself comes a little late there. */
    private static int turn(@NotNull Rail.Shape rail, float own) {
        return switch (rail) {
            case EAST_WEST, ASCENDING_EAST, ASCENDING_WEST -> 0;
            case NORTH_SOUTH, ASCENDING_NORTH, ASCENDING_SOUTH -> QUARTER;
            default -> Math.floorMod(Math.round(own), CIRCLE);
        };
    }

    private static int tilt(@NotNull Rail.Shape rail) {
        return switch (rail) {
            case ASCENDING_EAST, ASCENDING_SOUTH -> SLOPE;
            case ASCENDING_WEST, ASCENDING_NORTH -> -SLOPE;
            default -> 0;
        };
    }

    private static int tenths(double blocks) {
        return (int) Math.round(blocks * TENTHS);
    }
}
