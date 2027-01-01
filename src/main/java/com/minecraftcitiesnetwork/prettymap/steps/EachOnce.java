package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Set;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Goes through all that another plugin has, one after the other over several ticks, while some may come and go. Copying a long list
 * first would be one large step.
 *
 * @param <T> what the other plugin has
 */
public final class EachOnce<T> {

    private final Supplier<? extends Collection<? extends T>> all;
    private final Set<T> seen;
    private Iterator<? extends T> left;
    private boolean isSecondTime;

    /** @param all gives the same collection each time, which has to allow that somebody changes it meanwhile */
    public EachOnce(@NotNull Supplier<? extends Collection<? extends T>> all) {
        this.all = all;
        this.seen = Collections.newSetFromMap(new IdentityHashMap<>(all.get().size()));
        this.left = all.get().iterator();
    }

    /** Null when there is none left. */
    public @Nullable T next() {
        T next = nextUnseen();
        if (next == null && !this.isSecondTime && this.seen.size() < this.all.get().size()) {
            // One that gets another name meanwhile has another place then, and may have been passed over
            this.isSecondTime = true;
            this.left = this.all.get().iterator();
            next = nextUnseen();
        }
        return next;
    }

    private @Nullable T nextUnseen() {
        while (this.left.hasNext()) {
            T next = this.left.next();
            if (this.seen.add(next)) {
                return next;
            }
        }
        return null;
    }
}
