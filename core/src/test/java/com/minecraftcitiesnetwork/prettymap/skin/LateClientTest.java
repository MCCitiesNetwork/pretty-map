package com.minecraftcitiesnetwork.prettymap.skin;

import java.io.IOException;
import java.net.http.HttpClient;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LateClientTest {

    @Test
    void isMadeOnceAndOnlyWhenSomebodyAsks() throws IOException {
        try (LateClient client = new LateClient(HttpClient.newBuilder())) {
            Assertions.assertFalse(client.isMade());
            HttpClient first = client.get();
            Assertions.assertTrue(client.isMade());
            Assertions.assertSame(first, client.get());
        }
    }

    @Test
    void isNeverMadeAfterTheEnd() {
        LateClient client = new LateClient(HttpClient.newBuilder());
        client.close();
        Assertions.assertThrows(IOException.class, client::get);
        Assertions.assertFalse(client.isMade());
    }
}
