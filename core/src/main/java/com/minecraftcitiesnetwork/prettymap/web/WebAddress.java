package com.minecraftcitiesnetwork.prettymap.web;

import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Where the map can be opened.
 *
 * @param host        the address of this computer to listen on, 0.0.0.0 for all it has
 * @param port        0 takes any that is free
 * @param certificate null for plain http
 */
public record WebAddress(@NotNull String host, int port, @Nullable Certificate certificate) {

    /**
     * A certificate for https as the usual tools write it.
     *
     * @param chain the certificate and those it rests on, as PEM
     * @param key   its private key, as PEM
     */
    public record Certificate(@NotNull Path chain, @NotNull Path key) {
    }

    /**
     * For the log, once it can be opened.
     *
     * @param taken the port that it has now, as this one may leave the choice to the server
     */
    public @NotNull String describe(int taken) {
        return "Web server listening on " + (this.host.equals("0.0.0.0") ? "port " : this.host + ", port ") + taken + ".";
    }

    /** Why it could not be opened, and what the owner of the server can do about it. */
    public @NotNull String explain(@NotNull IOException problem) {
        String todo = ", then use /prettymap reload.";
        if (!isInTheWay(problem)) {
            return "The map could not be opened: " + problem.getMessage() + ". Fix web.yml" + todo;
        }
        return isOfThisComputer()
                ? "The map could not be opened because something else on this computer is already using port " + this.port
                + ". Choose a different port in web.yml" + todo
                : "The map could not be opened because this computer does not have the address " + this.host
                + ". Change address in web.yml" + todo;
    }

    /** Whether the port or the address is the trouble, so that nobody needs to know where in the code it happened. */
    public static boolean isInTheWay(@NotNull IOException problem) {
        return problem instanceof BindException || problem.getCause() instanceof BindException;
    }

    private boolean isOfThisComputer() {
        try {
            InetAddress address = InetAddress.getByName(this.host);
            return address.isAnyLocalAddress() || address.isLoopbackAddress() || NetworkInterface.getByInetAddress(address) != null;
        } catch (IOException ex) {
            return false;
        }
    }

    @Override
    public @NotNull String toString() {
        return (this.certificate == null ? "http" : "https") + " on " + this.host + ", port " + this.port;
    }
}
