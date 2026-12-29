package com.minecraftcitiesnetwork.prettymap.web;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/** Reads the two files of a certificate into what Java's https wants. */
final class CertificateReader {

    /** Only for the copy in memory, which never leaves it. */
    static final String PASSWORD = "in-memory";
    private static final Pattern KEY = Pattern.compile("-----BEGIN PRIVATE KEY-----([^-]+)-----END PRIVATE KEY-----");
    private static final Pattern OLDER_KEY = Pattern.compile("-----BEGIN (RSA|EC|ENCRYPTED) PRIVATE KEY-----");

    private CertificateReader() {
    }

    /** @throws IOException when the files cannot be used, with a message for the owner of the server */
    static @NotNull KeyStore read(@NotNull WebAddress.Certificate files) throws IOException {
        if (files.chain().toString().isEmpty() || files.key().toString().isEmpty()) {
            throw new IOException("https needs both certificate and certificate-key in web.yml");
        }
        byte[] chainBytes = bytes(files.chain());
        String keyText = new String(bytes(files.key()), StandardCharsets.US_ASCII);
        Matcher key = KEY.matcher(keyText);
        if (!key.find()) {
            throw new IOException(OLDER_KEY.matcher(keyText).find()
                    ? files.key() + " holds a key in another format. This turns it into the right one:"
                            + " openssl pkcs8 -topk8 -nocrypt -in " + files.key().getFileName() + " -out key.pem"
                    : "There is no private key in " + files.key());
        }
        try {
            Certificate[] chain = CertificateFactory.getInstance("X.509")
                    .generateCertificates(new ByteArrayInputStream(chainBytes)).toArray(new Certificate[0]);
            if (chain.length == 0) {
                throw new IOException("There is no certificate in " + files.chain());
            }
            PublicKey open = chain[0].getPublicKey();
            PrivateKey secret = KeyFactory.getInstance(open.getAlgorithm())
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getMimeDecoder().decode(key.group(1))));
            if (!belongTogether(secret, open)) {
                throw new IOException(files.key() + " is not the key of " + files.chain());
            }
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setKeyEntry("map", secret, PASSWORD.toCharArray(), chain);
            return store;
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IOException("Could not read the certificate " + files.chain() + " with the key " + files.key(), ex);
        }
    }

    /** A tool that renews both files may be caught between the two. */
    private static boolean belongTogether(@NotNull PrivateKey secret, @NotNull PublicKey open)
            throws GeneralSecurityException {
        String kind = switch (open.getAlgorithm()) {
            case "RSA" -> "SHA256withRSA";
            case "EC" -> "SHA256withECDSA";
            default -> open.getAlgorithm();
        };
        byte[] text = "PrettyMap".getBytes(StandardCharsets.US_ASCII);
        Signature signature = Signature.getInstance(kind);
        signature.initSign(secret);
        signature.update(text);
        byte[] signed = signature.sign();
        signature.initVerify(open);
        signature.update(text);
        return signature.verify(signed);
    }

    private static byte @NotNull [] bytes(@NotNull Path file) throws IOException {
        try {
            return Files.readAllBytes(file);
        } catch (NoSuchFileException ex) {
            throw new IOException("There is no file " + file, ex);
        } catch (IOException ex) {
            throw new IOException("The server may not read " + file, ex);
        }
    }
}
