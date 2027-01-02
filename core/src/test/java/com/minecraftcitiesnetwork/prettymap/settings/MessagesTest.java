package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class MessagesTest {

    private static final Pattern SAID = Pattern.compile("\\bsay\\('([a-z-]+)', '([^']*)'\\)");
    private static final Pattern MARKED = Pattern.compile("<[^>]*data-say=\"([^\"]*)\"[^>]*>([^<]*)");
    private static final Pattern ASKED = Pattern.compile("\"((?:game|cards|chats)\\.[a-z-]+)\"");

    private static @NotNull ConfigurationNode yaml(@NotNull String text) throws IOException {
        return YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(text))).build().load();
    }

    private static @NotNull Messages read(@NotNull String written) throws IOException {
        return Messages.of(yaml(written), yaml(Files.readString(Path.of("src/main/resources/settings/messages.yml"))));
    }

    @Test
    void whatIsMissingStaysEnglish() throws IOException {
        Messages messages = read("""
                language: de
                clock: 12
                page:
                  search: Suche
                  close: Close
                  made-up: Nothing
                cards:
                  days: '{count} Tage'
                """);
        Assertions.assertEquals(Map.of("search", "Suche"), messages.changed(), "only what the page does not know itself");
        Assertions.assertEquals("Layers", messages.of("page.layers"));
        Assertions.assertEquals("1.250 Tage", messages.count("cards.day", 1250));
        Assertions.assertEquals("1 day", messages.count("cards.day", 1));
        Assertions.assertEquals("4,5", messages.number(4.5, 1));
        Assertions.assertEquals(12, messages.clock());
    }

    @Test
    void whatMakesNoSenseCountsAsUsual() throws IOException {
        Messages messages = read("{language: '!', clock: 7, page: }");
        Assertions.assertEquals(Locale.ENGLISH, messages.language());
        Assertions.assertEquals(Messages.english().texts(), messages.texts());
        Assertions.assertEquals(24, messages.clock());
    }

    private static @NotNull List<Path> files(@NotNull String ending) throws IOException {
        List<Path> all = new ArrayList<>();
        try (Stream<Path> modules = Files.list(Path.of("../platforms/paper/modules"))) {
            // Never into their folders "build", where Gradle may be at work now
            for (Path sources : Stream.concat(Stream.of(Path.of("src/main"), Path.of("../platforms/paper/plugin/src/main")), modules.map(module -> module.resolve("src/main")).filter(Files::exists)).toList()) {
                try (Stream<Path> files = Files.walk(sources)) {
                    files.filter(file -> file.toString().endsWith(ending)).forEach(all::add);
                }
            }
        }
        return all;
    }

    /** The English of the page stands where it is needed, and in the file for owners. Both have to be the same. */
    @Test
    void thePageKnowsTheSameTexts() throws IOException {
        Map<String, String> known = new TreeMap<>();
        for (Path file : files(".js")) {
            SAID.matcher(Files.readString(file)).results().forEach(text -> note(known, text.group(1), text.group(2)));
        }
        String start = Files.readString(Path.of("src/main/resources/web/index.html"));
        SAID.matcher(start).results().forEach(text -> note(known, text.group(1), text.group(2)));
        for (Matcher tag = MARKED.matcher(start); tag.find();) {
            for (String part : tag.group(1).split(" ")) {
                String[] name = part.split(":");
                Matcher attribute = Pattern.compile(" " + name[0] + "=\"([^\"]*)\"").matcher(tag.group());
                note(known, name[1], name[0].equals("text") ? tag.group(2) : attribute.find() ? attribute.group(1) : "none");
            }
        }
        Map<String, String> english = Messages.english().texts().entrySet().stream().filter(text -> text.getKey().startsWith("page."))
                .collect(Collectors.toMap(text -> text.getKey().substring("page.".length()), Map.Entry::getValue, (one, other) -> one, TreeMap::new));
        Assertions.assertEquals(english, known);
    }

    private static void note(@NotNull Map<String, String> known, @NotNull String name, @NotNull String text) {
        String before = known.put(name, text);
        Assertions.assertTrue(before == null || before.equals(text), name + " is both " + before + " and " + text);
    }

    @Test
    void whatThePluginAsksForIsThere() throws IOException {
        Set<String> asked = new TreeSet<>();
        for (Path file : files(".java")) {
            ASKED.matcher(Files.readString(file)).results().forEach(name -> asked.add(name.group(1)));
        }
        Assertions.assertTrue(asked.size() > 5, "found " + asked);
        asked.removeAll(Messages.english().texts().keySet());
        Assertions.assertEquals(Set.of(), asked);
    }
}
