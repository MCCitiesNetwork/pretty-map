package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * What the owner of the server has set about drawing.
 *
 * @param share          how much of one core drawing may use, in percent
 * @param shareWhileBusy how much of that changes may still use while the server is busy. New land gets none then
 * @param rest           a place is drawn again after so many milliseconds at the earliest, however quickly somebody builds there
 * @param leisure        so many milliseconds changes wait for others in the same place while no page is open
 * @param hasNight       whether to find out where lamps shine
 * @param details        which kinds of blocks show the look of their own, such as the skins of heads, and what else shows, such as paintings
 */
public record DrawingRules(int share, int shareWhileBusy, long rest, long leisure, boolean hasNight, @NotNull Set<BlockDetail.Kind> details) {

    /** As it is when nothing is set. */
    public static final DrawingRules USUAL = new DrawingRules(50, 5, 400, 30_000, true, Set.of(BlockDetail.Kind.HEAD, BlockDetail.Kind.BANNER,
            BlockDetail.Kind.SIGN, BlockDetail.Kind.PAINTING, BlockDetail.Kind.FRAME, BlockDetail.Kind.DISPLAY, BlockDetail.Kind.TEXT, BlockDetail.Kind.MAP));

    /** Signs are not even read when the owner does not want them. */
    boolean hasSigns() {
        return this.details.contains(BlockDetail.Kind.SIGN);
    }

    /** As with signs. */
    boolean hasTexts() {
        return this.details.contains(BlockDetail.Kind.TEXT);
    }

    /** Whether it shows what maps in item frames show. */
    boolean hasMaps() {
        return this.details.contains(BlockDetail.Kind.MAP);
    }

    /** The same with another share. */
    @NotNull DrawingRules withShare(int percent) {
        return new DrawingRules(percent, this.shareWhileBusy, this.rest, this.leisure, this.hasNight, this.details);
    }

    /** How much of one core may be used now, and never nothing. */
    int shareNow(boolean isBusy) {
        return Math.max(1, isBusy ? Math.min(this.share, this.shareWhileBusy) : this.share);
    }
}
