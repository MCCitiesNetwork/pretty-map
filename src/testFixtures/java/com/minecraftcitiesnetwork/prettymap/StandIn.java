package com.minecraftcitiesnetwork.prettymap;

import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.TypeKind;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Something of the server or of another plugin that knows only the answers it was given, so whoever asks for more fails. */
public final class StandIn {

    private static final ClassDesc ANSWERS = Map.class.describeConstable().orElseThrow();

    private StandIn() {
    }

    /**
     * For an interface, and for a class that others may extend. What these do themselves they still do, unless there is an answer. A class that
     * cannot be made from nothing has empty fields.
     *
     * @param answers by the names of methods. One that is a {@link Supplier} is asked each time
     */
    public static <T> @NotNull T of(@NotNull Class<T> kind, @NotNull Map<String, Object> answers) {
        if (!kind.isInterface()) {
            return ofClass(kind, answers);
        }
        return kind.cast(Proxy.newProxyInstance(StandIn.class.getClassLoader(), new Class<?>[] {kind}, (self, method, given) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> self == given[0];
                    case "hashCode" -> System.identityHashCode(self);
                    default -> answers.getOrDefault("toString", kind.getSimpleName()).toString();
                };
            }
            return method.isDefault() && !answers.containsKey(method.getName()) ? InvocationHandler.invokeDefault(self, method, given)
                    : answer(answers, kind.getSimpleName(), method.getName());
        }));
    }

    /** What the methods of all of them call, also of classes that lie elsewhere. */
    public static @Nullable Object answer(@NotNull Map<String, Object> answers, @NotNull String kind, @NotNull String method) {
        if (!answers.containsKey(method)) {
            throw new AssertionError("Nobody should ask a " + kind + " for " + method);
        }
        return answers.get(method) instanceof Supplier<?> supplier ? supplier.get() : answers.get(method);
    }

    /** Java itself makes stand-ins for interfaces only. */
    private static <T> @NotNull T ofClass(@NotNull Class<T> kind, @NotNull Map<String, Object> answers) {
        Map<String, Method> methods = new HashMap<>();
        Stream.concat(Stream.of(kind.getMethods()), Stream.of(kind.getDeclaredMethods())).filter(method -> method.getDeclaringClass() != Object.class
                && !Modifier.isFinal(method.getModifiers()) && (Modifier.isAbstract(method.getModifiers()) || answers.containsKey(method.getName())))
                .forEach(method -> methods.putIfAbsent(method.getName() + type(method).descriptorString(), method));
        boolean canBegin = Stream.of(kind.getDeclaredConstructors()).anyMatch(begin -> begin.getParameterCount() == 0 && !Modifier.isPrivate(begin.getModifiers()));
        ClassDesc name = ClassDesc.of(kind.getName() + "StandIn");
        byte[] made = ClassFile.of().build(name, to -> {
            to.withSuperclass(desc(kind)).withField("answers", ANSWERS, ClassFile.ACC_PUBLIC);
            if (canBegin) {
                to.withMethodBody(ConstantDescs.INIT_NAME, ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC,
                        code -> code.aload(0).invokespecial(desc(kind), ConstantDescs.INIT_NAME, ConstantDescs.MTD_void).return_());
            }
            methods.values().forEach(method -> to.withMethodBody(method.getName(), type(method), ClassFile.ACC_PUBLIC,
                    code -> ask(code.aload(0).getfield(name, "answers", ANSWERS), kind, method)));
        });
        try {
            Class<?> there = MethodHandles.privateLookupIn(kind, MethodHandles.lookup()).defineHiddenClass(made, true).lookupClass();
            Object one = canBegin ? there.getDeclaredConstructor().newInstance() : bare(there);
            there.getField("answers").set(one, answers);
            return kind.cast(one);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Nobody can stand in for a " + kind.getSimpleName(), ex);
        }
    }

    /** One of which nothing was ever begun, such as a plugin, which only the server can make. */
    public static <T> @NotNull T bare(@NotNull Class<T> kind) {
        try {
            // Known only by its name, or the compiler warns of it
            Class<?> factory = Class.forName("sun.reflect.ReflectionFactory");
            Constructor<?> bare = (Constructor<?>) factory.getMethod("newConstructorForSerialization", Class.class, Constructor.class)
                    .invoke(factory.getMethod("getReflectionFactory").invoke(null), kind, Object.class.getDeclaredConstructor());
            return kind.cast(bare.newInstance());
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Nobody can make a " + kind.getSimpleName(), ex);
        }
    }

    /** Changes what nobody else may. @param of null for what belongs to the class itself */
    public static void set(@NotNull Class<?> in, @Nullable Object of, @NotNull String field, @Nullable Object value) {
        try {
            Field found = in.getDeclaredField(field);
            found.setAccessible(true);
            found.set(of, value);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("There is no " + field + " in " + in.getSimpleName(), ex);
        }
    }

    private static void ask(@NotNull CodeBuilder code, @NotNull Class<?> kind, @NotNull Method method) {
        code.ldc(kind.getSimpleName()).ldc(method.getName()).invokestatic(desc(StandIn.class), "answer",
                MethodTypeDesc.of(ConstantDescs.CD_Object, ANSWERS, ConstantDescs.CD_String, ConstantDescs.CD_String));
        Class<?> type = method.getReturnType();
        if (type == void.class) {
            code.pop().return_();
        } else if (type.isPrimitive()) {
            ClassDesc box = desc(MethodType.methodType(type).wrap().returnType());
            code.checkcast(box).invokevirtual(box, type.getName() + "Value", MethodTypeDesc.of(desc(type))).return_(TypeKind.from(type));
        } else {
            code.checkcast(desc(type)).areturn();
        }
    }

    private static @NotNull MethodTypeDesc type(@NotNull Method method) {
        return MethodType.methodType(method.getReturnType(), method.getParameterTypes()).describeConstable().orElseThrow();
    }

    private static @NotNull ClassDesc desc(@NotNull Class<?> of) {
        return of.describeConstable().orElseThrow();
    }
}
