package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * Packs files before {@link PieceStore} writes them, so that the one thread that writes has less to do. Use one per
 * thread.
 */
public final class EarlyPacker {

    private final Packer packer = new Packer();
    private ByteBuffer room = ByteBuffer.allocate(0);

    /**
     * Packs only the files of which all four pieces are here. What the others hold besides is up to the store.
     *
     * @return just what the store would make of the same pieces
     */
    public @NotNull Map<PieceStore.Key, byte[]> pack(@NotNull Collection<Piece> pieces) {
        Map<PieceStore.Key, byte[]> packed = new HashMap<>();
        for (Map.Entry<PieceStore.Key, List<Piece>> file : PieceStore.files(pieces).entrySet()) {
            ByteBuffer[] parts = new ByteBuffer[PieceStore.PIECES];
            int here = 0;
            for (Piece piece : file.getValue()) {
                parts[PieceStore.partOf(piece)] = piece.content();
                here |= 1 << PieceStore.partOf(piece);
            }
            if (here == (1 << PieceStore.PIECES) - 1) {
                this.room = PieceStore.join(parts, this.room);
                packed.put(file.getKey(), this.packer.zip(this.room, true));
            }
        }
        return packed;
    }
}
