package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.Iterator;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the few that somebody asks for among many. One that nobody asks for takes far less time than to ask the clock whether there
 * is time left, so a step goes past many of them.
 *
 * @param <T> what the other plugin has
 */
public final class Sought<T> {

    private static final int PASSED_AT_ONCE = 100;

    private final Iterator<? extends T> left;
    private final Predicate<? super T> isSought;

    /** @param all nobody may change them meanwhile */
    public Sought(@NotNull Iterable<? extends T> all, @NotNull Predicate<? super T> isSought) {
        this.left = all.iterator();
        this.isSought = isSought;
    }

    /** Hands over one at most. Returns whether there may be another. */
    public boolean goOn(@NotNull Consumer<? super T> to) {
        for (int i = 0; i < PASSED_AT_ONCE && this.left.hasNext(); i++) {
            T next = this.left.next();
            if (this.isSought.test(next)) {
                to.accept(next);
                break;
            }
        }
        return this.left.hasNext();
    }
}
