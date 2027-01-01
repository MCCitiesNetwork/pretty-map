package com.minecraftcitiesnetwork.prettymap.quickshop;

import org.jetbrains.annotations.NotNull;

/**
 * What QuickShop last counted in a chest, in deals: a deal is as many items as change hands at once. Below 0 is what it did not count,
 * as it only counts what a shop needs.
 *
 * @param stock  how many deals are there
 * @param space  for how many more there is room
 * @param isAnew whether what was counted before is worth nothing any more
 */
record Count(int stock, int space, boolean isAnew) {

    static final Count NOTHING_KNOWN = new Count(-1, -1, true);

    @NotNull Count then(@NotNull Count newer) {
        return newer.isAnew ? newer : new Count(newer.stock < 0 ? this.stock : newer.stock, newer.space < 0 ? this.space : newer.space, this.isAnew);
    }
}
