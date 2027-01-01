package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.minecraftcitiesnetwork.prettymap.marker.bukkit.ItemReader;
import io.papermc.paper.datacomponent.DataComponentType;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import io.papermc.paper.inventory.tooltip.TooltipContext;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

/** Finds out what players read of an item. Any thread, with an item that no other one uses. */
final class Goods {

    /** The price has to fit into the title as well. */
    private static final int LONGEST_NAME = 60;
    private static final int LONGEST_ABOUT = 300;

    private Goods() {
    }

    static @NotNull ItemFacts read(@NotNull ItemStack item) {
        Component own = item.getData(DataComponentTypes.CUSTOM_NAME);
        ItemStack bare = item.clone();
        bare.unsetData(DataComponentTypes.CUSTOM_NAME);
        String kind = plain(bare.effectiveName());
        String given = own == null ? "" : plain(own);
        NamespacedKey key = item.getType().getKey();
        return new ItemFacts(cut(given.isEmpty() ? kind : kind + " \"" + given + "\"", LONGEST_NAME), cut(about(bare), LONGEST_ABOUT),
                item.getMaxStackSize(), List.of(key.getKey(), key.asString(), kind), ItemReader.icon(item, null));
    }

    /** The lines under the name when the mouse is over the item. Without what it does in a hand, and what heads say of their profile. */
    private static @NotNull String about(@NotNull ItemStack bare) {
        TooltipDisplay shown = bare.getData(DataComponentTypes.TOOLTIP_DISPLAY);
        TooltipDisplay.Builder less = TooltipDisplay.tooltipDisplay().addHiddenComponents(DataComponentTypes.ATTRIBUTE_MODIFIERS, DataComponentTypes.PROFILE);
        if (shown != null) {
            less.hideTooltip(shown.hideTooltip()).addHiddenComponents(shown.hiddenComponents().toArray(DataComponentType[]::new));
        }
        bare.setData(DataComponentTypes.TOOLTIP_DISPLAY, less.build());
        Stream<String> lines = bare.computeTooltipLines(TooltipContext.create(false, false), null).stream().skip(1).map(Goods::plain);
        // Under an empty line, potions tell what drinking them does
        boolean isPotion = bare.hasData(DataComponentTypes.POTION_CONTENTS);
        return (isPotion ? lines.takeWhile(line -> !line.isEmpty()) : lines.filter(line -> !line.isEmpty()))
                .collect(Collectors.joining(", ")).replace(":, ", ": ");
    }

    private static @NotNull String plain(@NotNull Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text).strip();
    }

    private static @NotNull String cut(@NotNull String text, int longest) {
        return text.length() <= longest ? text : text.substring(0, longest - 3).strip() + "...";
    }
}
