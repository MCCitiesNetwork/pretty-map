package com.minecraftcitiesnetwork.prettymap.lands;

import java.lang.reflect.Proxy;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/** Something of Lands or of the server that knows only the answers it was given, so whoever asks for more fails. */
final class StandIn {

    private StandIn() {
    }

    /** @param answers by the names of methods */
    static <T> @NotNull T of(@NotNull Class<T> kind, @NotNull Map<String, Object> answers) {
        return kind.cast(Proxy.newProxyInstance(StandIn.class.getClassLoader(), new Class<?>[] {kind}, (self, method, given) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> self == given[0];
                    case "hashCode" -> System.identityHashCode(self);
                    default -> answers.getOrDefault("toString", kind.getSimpleName()).toString();
                };
            }
            if (!answers.containsKey(method.getName())) {
                throw new AssertionError("Nobody should ask a " + kind.getSimpleName() + " for " + method.getName());
            }
            return answers.get(method.getName());
        }));
    }
}
