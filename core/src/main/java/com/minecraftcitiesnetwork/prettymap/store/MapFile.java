package com.minecraftcitiesnetwork.prettymap.store;

import org.jetbrains.annotations.NotNull;

/**
 * A file as it is given to a page.
 *
 * @param packed  its content, packed with gzip
 * @param isFixed whether the same address will always stand for the same content, so that browsers may keep it for good
 */
public record MapFile(byte @NotNull [] packed, boolean isFixed) {
}
