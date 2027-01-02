package com.minecraftcitiesnetwork.prettymap.nexo;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * A new list, which is compared with the old one while it grows. So no moment has to compare all of a long one.
 *
 * @param <T> what is in it
 */
final class Changes<T> {

    private final List<T> before;
    private final List<T> now = new ArrayList<>();
    private boolean isOther;

    Changes(@NotNull List<T> before) {
        this.before = before;
    }

    void add(@NotNull T one) {
        this.isOther = this.isOther || this.now.size() >= this.before.size() || !one.equals(this.before.get(this.now.size()));
        this.now.add(one);
    }

    @NotNull List<T> all() {
        return List.copyOf(this.now);
    }

    /** @param old what is there now, which may be another list than at the beginning */
    boolean isSameAs(@NotNull List<T> old) {
        return old == this.before ? !this.isOther && this.now.size() == old.size() : this.now.equals(old);
    }
}
