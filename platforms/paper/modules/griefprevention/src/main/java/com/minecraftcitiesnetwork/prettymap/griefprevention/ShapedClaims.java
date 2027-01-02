package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import me.ryanhamshire.GriefPrevention.Claim;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What only GriefPrevention3D knows of a claim. It takes the place of GriefPrevention and has the same classes, with more
 * in them, so all of that is looked for by its name.
 */
final class ShapedClaims {

    private final @Nullable Method corners;
    private final @Nullable Method isThreeD;

    private ShapedClaims(@Nullable Method corners, @Nullable Method isThreeD) {
        this.corners = corners;
        this.isThreeD = isThreeD;
    }

    static @NotNull ShapedClaims find() {
        return new ShapedClaims(method(Claim.class, "getShapedCorners"), method(Claim.class, "is3D"));
    }

    private static @Nullable Method method(@NotNull Class<?> of, @NotNull String name) {
        try {
            return of.getMethod(name);
        } catch (NoSuchMethodException ex) {
            return null;
        }
    }

    /** Whether the claim ends at a height of its own. */
    boolean hasHeights(@NotNull Claim claim) {
        return this.isThreeD != null && Boolean.TRUE.equals(ask(this.isThreeD, claim));
    }

    /** Null for a claim with four corners. */
    @Nullable List<Shape.Corner> outline(@NotNull Claim claim) {
        if (this.corners == null || !(ask(this.corners, claim) instanceof List<?> points) || points.isEmpty()) {
            return null;
        }
        List<int[]> blocks = new ArrayList<>(points.size());
        for (Object point : points) {
            Method x = method(point.getClass(), "x");
            Method z = method(point.getClass(), "z");
            if (x == null || z == null) {
                return null;
            }
            blocks.add(new int[] {((Number) ask(x, point)).intValue(), ((Number) ask(z, point)).intValue()});
        }
        List<Shape.Corner> outline = Outline.ofBlocks(blocks);
        return outline.size() < 4 ? null : outline;
    }

    private static @NotNull Object ask(@NotNull Method method, @NotNull Object of) {
        try {
            Object answer = method.invoke(of);
            return answer == null ? List.of() : answer;
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("The module griefprevention does not support this version of GriefPrevention3D", ex);
        }
    }
}
