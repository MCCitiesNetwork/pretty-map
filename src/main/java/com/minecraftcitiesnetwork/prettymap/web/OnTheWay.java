package com.minecraftcitiesnetwork.prettymap.web;

import java.util.IdentityHashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * Knows how much memory answers need that visitors have not taken yet. Otherwise somebody who asks for thousands of files and reads
 * none of them would fill the memory that the game needs.
 */
final class OnTheWay {

    private final long most;
    /** How many answers wait with each content. What many get at once, such as markers, is in memory only once. */
    private final Map<byte[], Integer> contents = new IdentityHashMap<>();
    private long size;

    /** @param most how many bytes may wait */
    OnTheWay(long most) {
        this.most = most;
    }

    synchronized boolean isFull() {
        return this.size >= this.most;
    }

    /** How many bytes wait now. */
    synchronized long size() {
        return this.size;
    }

    synchronized void add(byte @NotNull [] content) {
        if (this.contents.merge(content, 1, Integer::sum) == 1) {
            this.size += content.length;
        }
    }

    synchronized void remove(byte @NotNull [] content) {
        if (this.contents.computeIfPresent(content, (same, count) -> count == 1 ? null : count - 1) == null) {
            this.size -= content.length;
        }
    }
}
