package com.minecraftcitiesnetwork.prettymap.directions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NetworkTest {

    @TempDir
    private Path folder;

    private void write(String config, String names) throws IOException {
        Files.writeString(this.folder.resolve("config.yml"), config);
        Files.writeString(this.folder.resolve("names.yml"), names);
    }

    @Test
    void linesHaveTheirNamesAndStops() throws IOException, InvalidConfigurationException {
        write("""
                transfer-penalty: 50
                lines:
                  harbour:
                    type: Train
                    stops: [a, b]
                  plain:
                    type: bus
                    stops: [b]
                """, """
                line-display-names:
                  harbour: <#FFE22B>Harbour Line</#FFE22B>
                stop-display-names:
                  a: <bold>Old Town</bold>
                """);
        List<Network.Line> lines = Network.read(this.folder).lines();
        Assertions.assertEquals(new Network.Line("harbour", "train", "Harbour Line",
                List.of(new Network.Stop("a", "Old Town"), new Network.Stop("b", "b"))), lines.getFirst());
        Assertions.assertEquals("plain", lines.get(1).name());
    }

    @Test
    void aFileWithoutLinesIsFine() throws IOException, InvalidConfigurationException {
        write("transfer-penalty: 50", "");
        Assertions.assertEquals(List.of(), Network.read(this.folder).lines());
    }

    @Test
    void aBrokenFileIsAnErrorAndNotAnEmptyMap() throws IOException {
        write("lines: [", "");
        Assertions.assertThrows(InvalidConfigurationException.class, () -> Network.read(this.folder));
    }
}
