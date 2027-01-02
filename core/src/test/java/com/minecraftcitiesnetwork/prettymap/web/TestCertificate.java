package com.minecraftcitiesnetwork.prettymap.web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.UUID;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.jetbrains.annotations.NotNull;

/** A certificate for 127.0.0.1 that nobody else trusts, made anew for each test. */
record TestCertificate(@NotNull String chain, @NotNull String key, @NotNull X509Certificate open) {

    private static final String PASSWORD = "for-tests";

    static @NotNull TestCertificate make(@NotNull Path folder, @NotNull String kind)
            throws IOException, InterruptedException, GeneralSecurityException {
        Path store = folder.resolve(UUID.randomUUID() + ".p12");
        Process keytool = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", "test", "-keyalg", kind, "-dname", "CN=test", "-ext", "san=ip:127.0.0.1",
                "-storetype", "PKCS12", "-keystore", store.toString(), "-storepass", PASSWORD)
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        if (keytool.waitFor() != 0) {
            throw new IOException("keytool could not make a certificate");
        }
        KeyStore made = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(store)) {
            made.load(in, PASSWORD.toCharArray());
        }
        X509Certificate open = (X509Certificate) made.getCertificate("test");
        return new TestCertificate(pem("CERTIFICATE", open.getEncoded()),
                pem("PRIVATE KEY", made.getKey("test", PASSWORD.toCharArray()).getEncoded()), open);
    }

    private static @NotNull String pem(@NotNull String kind, byte @NotNull [] content) {
        return "-----BEGIN " + kind + "-----\n" + Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(content)
                + "\n-----END " + kind + "-----\n";
    }

    @NotNull WebAddress.Certificate write(@NotNull Path folder) throws IOException {
        return new WebAddress.Certificate(Files.writeString(folder.resolve("chain.pem"), this.chain),
                Files.writeString(folder.resolve("key.pem"), this.key));
    }

    /** Trusts this certificate and no other. */
    @NotNull SSLContext trusted() throws IOException, GeneralSecurityException {
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, null);
        store.setCertificateEntry("test", this.open);
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(store);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, trust.getTrustManagers(), null);
        return context;
    }
}
