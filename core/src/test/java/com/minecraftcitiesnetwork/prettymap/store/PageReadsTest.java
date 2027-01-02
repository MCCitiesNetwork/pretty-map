package com.minecraftcitiesnetwork.prettymap.store;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

/** The scripts of the page have to read what the server writes. Without Node this is left out, but never on GitHub. */
@Execution(ExecutionMode.CONCURRENT)
class PageReadsTest {

    private final Random random = new Random(Long.getLong("prettymap.seed", 7));

    @TempDir
    private Path folder;

    private static boolean hasNode() {
        return Arrays.stream(System.getenv("PATH").split(File.pathSeparator))
                .anyMatch(path -> Files.isExecutable(Path.of(path, "node")) || Files.isExecutable(Path.of(path, "node.exe")));
    }

    private void write(@NotNull String name, @NotNull ByteBuffer file) throws IOException {
        Files.write(this.folder.resolve(name), Arrays.copyOf(file.array(), file.limit()));
    }

    private byte @NotNull [] change(byte @NotNull [] old) {
        int at = this.random.nextInt(old.length);
        byte[] more = new byte[this.random.nextInt(300)];
        this.random.nextBytes(more);
        ByteBuffer now = ByteBuffer.allocate(old.length + more.length);
        return now.put(old, 0, at).put(more).put(old, at, old.length - at).array();
    }

    @Test
    void thePageReadsWhatTheServerWrites() throws IOException, InterruptedException {
        Assumptions.assumeTrue(System.getenv("CI") != null || hasNode(), "Node is there");
        for (int kinds : new int[] {5, 60, 254, 900, 12_000}) {
            ByteBuffer plain = DenseTest.file(DenseTest.piece(this.random, kinds, 0), new byte[0],
                    DenseTest.piece(this.random, kinds, 300), DenseTest.piece(this.random, kinds, 1));
            write(kinds + ".plain", plain);
            write(kinds + ".dense", new Dense().shrink(plain));
        }
        // The last one has so many runs that the program of the page has no room for them
        for (int kinds : new int[] {2, 60, 900, 60_000, 60_001}) {
            ByteBuffer plain = kinds > 60_000 ? GuesserTest.land(this.random, kinds, 1, 350) : GuesserTest.land(this.random, kinds, 8, 30);
            write(kinds + ".whole", plain);
            byte[] guessed = new Guesser().pack(plain);
            Assertions.assertNotNull(guessed);
            Files.write(this.folder.resolve(kinds + ".guessed"), guessed);
        }
        for (int count = 1; count <= 5; count++) {
            Steps<String> steps = new Steps<>();
            byte[] old = DenseTest.piece(this.random, 60, 0);
            byte[] now = old;
            for (int i = 0; i < count; i++) {
                byte[] next = change(now);
                steps.add("a", i, i + 1, ByteBuffer.wrap(now), ByteBuffer.wrap(next));
                now = next;
            }
            byte[] packed = steps.between("a", 0, count);
            Assertions.assertNotNull(packed);
            Files.write(this.folder.resolve(count + ".old"), old);
            Files.write(this.folder.resolve(count + ".steps"), Pack.unzip(packed));
            Files.write(this.folder.resolve(count + ".now"), now);
        }
        Process node = new ProcessBuilder("node", "--no-warnings", "src/test/page/read-files.js", this.folder.toString())
                .redirectErrorStream(true).start();
        String said = new String(node.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        Assertions.assertEquals(0, node.waitFor(), said);
        Assertions.assertEquals("5 files, 5 guessed, 5 changes", said.strip());
    }
}
