package com.minecraftcitiesnetwork.prettymap.command;

import com.minecraftcitiesnetwork.prettymap.settings.TestSettings;
import com.minecraftcitiesnetwork.prettymap.web.WebAddress;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PrettyMapCommandTest {

    private static final WebAddress EVERYWHERE = new WebAddress("0.0.0.0", 8110, null);

    private static @NotNull InetSocketAddress joined(@NotNull String host) {
        return InetSocketAddress.createUnresolved(host, 25565);
    }

    @Test
    void theNameThatTheOwnerJoinedWithLeadsToTheMap() {
        Assertions.assertEquals("http://play.example.com:8110", PrettyMapCommand.guess(joined("play.example.com"), EVERYWHERE));
        Assertions.assertEquals("http://play.example.com:8110", PrettyMapCommand.guess(joined("play.example.com."), EVERYWHERE));
        Assertions.assertEquals("http://10.0.0.5:8110", PrettyMapCommand.guess(joined("10.0.0.5"), EVERYWHERE));
        Assertions.assertEquals("http://[2001:db8::1]:8110", PrettyMapCommand.guess(joined("2001:db8::1"), EVERYWHERE));
    }

    @Test
    void nothingIsGuessedWhereItWouldBeWrong() {
        Assertions.assertNull(PrettyMapCommand.guess(null, EVERYWHERE));
        Assertions.assertNull(PrettyMapCommand.guess(joined("odd\0name"), EVERYWHERE));
        Assertions.assertNull(PrettyMapCommand.guess(joined("a.example"), new WebAddress("127.0.0.1", 8110, null)));
        Assertions.assertNull(PrettyMapCommand.guess(joined("a.example"), new WebAddress("0.0.0.0", 443,
                new WebAddress.Certificate(Path.of("a"), Path.of("b")))));
    }

    @Test
    void aPlaceIsAddedToTheLink() {
        Assertions.assertEquals("https://map.example.com?at=the_end/-5,12,300",
                PrettyMapCommand.placeOn("https://map.example.com", "the_end", -5, 12));
        Assertions.assertEquals("https://example.com/map/?at=a/0,0,300",
                PrettyMapCommand.placeOn("https://example.com/map/#b/1,2,3", "a", 0, 0));
    }

    /** Somebody who may do only this, and what they were told. */
    private record Somebody(@NotNull Set<String> permissions, @NotNull List<Component> heard) {

        private @NotNull CommandSourceStack source() {
            CommandSender sender = (CommandSender) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {CommandSender.class},
                    (self, method, arguments) -> switch (method.getName()) {
                        case "hasPermission" -> this.permissions.contains(String.valueOf(arguments[0]));
                        case "sendMessage" -> {
                            this.heard.add((Component) arguments[0]);
                            yield null;
                        }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            return (CommandSourceStack) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {CommandSourceStack.class},
                    (self, method, arguments) -> {
                        if (method.getName().equals("getSender")) {
                            return sender;
                        }
                        throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private static @NotNull MapOwner owner(@NotNull String... changed) {
        return (MapOwner) Proxy.newProxyInstance(MapOwner.class.getClassLoader(), new Class<?>[] {MapOwner.class}, (self, method, arguments) ->
                switch (method.getName()) {
                    case "layers" -> new TreeMap<>(Map.of(":shops", "Shops", "realty:plots", "Plots"));
                    case "map" -> null;
                    case "findChangedFiles" -> {
                        @SuppressWarnings("unchecked")
                        Consumer<List<String>> answer = (Consumer<List<String>>) arguments[0];
                        answer.accept(List.of(changed));
                        yield null;
                    }
                    case "settings" -> TestSettings.with(List.of(), Map.of());
                    case "state" -> MapOwner.State.STARTING;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static @NotNull Set<String> allowed(@NotNull String... permissions) {
        LiteralArgumentBuilder<CommandSourceStack> root = new PrettyMapCommand(owner()).root();
        PrettyMapCommand.hideFromOthers(root);
        CommandSourceStack source = new Somebody(Set.of(permissions), new ArrayList<>()).source();
        CommandNode<CommandSourceStack> command = root.build();
        return command.canUse(source) ? command.getChildren().stream().filter(child -> child.canUse(source)).map(CommandNode::getName)
                .collect(Collectors.toCollection(TreeSet::new)) : Set.of("nothing at all");
    }

    @Test
    void everybodyMayDoOnlyWhatTheyAreAllowedTo() {
        Assertions.assertEquals(Set.of("nothing at all"), allowed());
        Assertions.assertEquals(Set.of(), allowed("prettymap.use"));
        Set<String> moderating = Set.of("status", "redraw", "pause", "resume", "layers");
        Assertions.assertEquals(moderating, allowed("prettymap.moderate"));
        Assertions.assertEquals(Set.of("accept", "link", "page", "reload"), allowed("prettymap.admin"), "the others come with it as its children");
    }

    @Test
    void layersAreListedByTheirIds() throws CommandSyntaxException {
        LiteralArgumentBuilder<CommandSourceStack> root = new PrettyMapCommand(owner()).root();
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(root);
        Somebody moderator = new Somebody(Set.of("prettymap.moderate"), new ArrayList<>());
        dispatcher.execute("prettymap layers", moderator.source());
        dispatcher.execute("prettymap pause", moderator.source());
        dispatcher.execute("prettymap", moderator.source());
        Assertions.assertEquals(List.of("[PrettyMap] Layers of the map:\n[PrettyMap] :shops  Shops\n[PrettyMap] realty:plots  Plots",
                "[PrettyMap] The map is starting.", "[PrettyMap] You don't have permission to do this."), moderator.heard.stream().map(PrettyMapCommandTest::text).toList());
    }

    private static @NotNull List<String> answers(@NotNull MapOwner owner, @NotNull String command, @NotNull String... permissions)
            throws CommandSyntaxException {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(new PrettyMapCommand(owner).root());
        Somebody somebody = new Somebody(Set.of(permissions), new ArrayList<>());
        dispatcher.execute(command, somebody.source());
        return somebody.heard.stream().map(PrettyMapCommandTest::text).toList();
    }

    @Test
    void adminsHearOfFilesThatTheMapDoesNotFollowYet() throws CommandSyntaxException {
        String[] admin = {"prettymap.use", "prettymap.moderate", "prettymap.admin"};
        String one = "[PrettyMap] web.yml changed since the last start or reload. To apply that, use /prettymap reload";
        for (String command : new String[] {"prettymap", "prettymap status"}) {
            Assertions.assertEquals(List.of("[PrettyMap] The map is starting.", one), answers(owner("web.yml"), command, admin));
            Assertions.assertEquals(List.of("[PrettyMap] The map is starting."), answers(owner(), command, admin));
        }
        Assertions.assertEquals("[PrettyMap] page.yml, web.yml changed since the last start or reload. To apply that, use /prettymap reload",
                answers(owner("page.yml", "web.yml"), "prettymap status", admin).getLast());
        Assertions.assertEquals(List.of("[PrettyMap] The map is starting."), answers(owner("web.yml"), "prettymap status", "prettymap.moderate"),
                "who cannot reload hears nothing of it");
    }

    /** Players see who answers by what they typed. */
    @Test
    void onlyTheConsoleReadsTheNameOfThePlugin() {
        Component lines = Component.text("One").appendNewline().append(Component.text("Two\nThree", NamedTextColor.AQUA));
        Assertions.assertEquals("[PrettyMap] One\n[PrettyMap] Two\n[PrettyMap] Three", told(CommandSender.class, lines));
        Assertions.assertEquals("One\nTwo\nThree", told(Player.class, lines));
    }

    private static @NotNull String told(@NotNull Class<? extends CommandSender> kind, @NotNull Component text) {
        List<Component> heard = new ArrayList<>();
        PrettyMapCommand.tell(kind.cast(Proxy.newProxyInstance(kind.getClassLoader(), new Class<?>[] {kind}, (proxy, method, arguments) -> {
            heard.add((Component) arguments[0]);
            return null;
        })), text);
        return text(heard.getFirst());
    }

    private static @NotNull String text(@NotNull Component component) {
        return (component instanceof TextComponent text ? text.content() : "")
                + component.children().stream().map(PrettyMapCommandTest::text).collect(Collectors.joining());
    }
}
