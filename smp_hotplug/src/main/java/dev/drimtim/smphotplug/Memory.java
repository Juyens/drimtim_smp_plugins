package dev.drimtim.smphotplug;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads and writes the references of any object, private or final, from any thread.
 *
 * <p>The caches keep the classes they describe alive, so every operation uses its own
 * instance and throws it away. A shared one would hold on to the plugins being removed.
 */
final class Memory {


    private static final MethodHandles.Lookup LOOKUP = Jvm.trustedLookup();
    private static final MethodHandle GET;
    private static final MethodHandle PUT;
    private static final MethodHandle OFFSET;
    private static final MethodHandle NAMED_OFFSET;
    private static final MethodHandle STATIC_OFFSET;
    private static final MethodHandle STATIC_BASE;

    static {
        try {
            // The JDK's own Unsafe: the public one prints a warning and refuses records.
            Class<?> type = Class.forName("jdk.internal.misc.Unsafe");
            Object unsafe = LOOKUP.findStatic(type, "getUnsafe", MethodType.methodType(type)).invoke();
            GET = LOOKUP.bind(unsafe, "getReference", MethodType.methodType(Object.class, Object.class, long.class));
            PUT = LOOKUP.bind(
                    unsafe,
                    "putReferenceVolatile",
                    MethodType.methodType(void.class, Object.class, long.class, Object.class));
            OFFSET = LOOKUP.bind(unsafe, "objectFieldOffset", MethodType.methodType(long.class, Field.class));
            NAMED_OFFSET = LOOKUP.bind(
                    unsafe, "objectFieldOffset", MethodType.methodType(long.class, Class.class, String.class));
            STATIC_OFFSET = LOOKUP.bind(unsafe, "staticFieldOffset", MethodType.methodType(long.class, Field.class));
            STATIC_BASE = LOOKUP.bind(unsafe, "staticFieldBase", MethodType.methodType(Object.class, Field.class));
        } catch (Throwable e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final List<String> HIDDEN = List.of("classValueMap", "classData");

    private record Layout(long[] offsets, Class<?>[] types, String[] names) {}

    private static final Layout EMPTY = new Layout(new long[0], new Class<?>[0], new String[0]);

    private final Map<Class<?>, Layout> instances = new HashMap<>();
    private final Map<Class<?>, Layout> statics = new HashMap<>();
    private final PluginLinks links = new PluginLinks();

    static MethodHandles.Lookup lookup() {
        return LOOKUP;
    }

    /** The references an object holds, or the static ones when it is a class. */
    Object[] values(Object object) {
        if (object instanceof Object[] array) {
            return array.clone();
        }
        Layout layout = layout(object);
        Object[] values = new Object[layout.offsets.length];
        Object base = values.length == 0 ? null : base(object);
        for (int i = 0; i < values.length; i++) {
            values[i] = get(base, layout.offsets[i]);
        }
        return values;
    }

    /** Whether objects of the type cannot lead to anything else: numbers, names, positions. */
    boolean isLeaf(Class<?> type) {
        if (type.isArray()) {
            return type.getComponentType().isPrimitive() || type.getComponentType() == String.class;
        }
        for (Class<?> field : instances.computeIfAbsent(type, this::instanceLayout).types) {
            if (field != String.class) {
                return false;
            }
        }
        return true;
    }

    String name(Object holder, int index) {
        return holder instanceof Object[] ? "[" + index + "]" : layout(holder).names[index];
    }

    Class<?> type(Object holder, int index) {
        return holder instanceof Object[] array
                ? array.getClass().getComponentType()
                : layout(holder).types[index];
    }

    Object read(Object holder, int index) {
        return holder instanceof Object[] array
                ? index < array.length ? array[index] : null
                : get(base(holder), layout(holder).offsets[index]);
    }

    void write(Object holder, int index, Object value) {
        if (holder instanceof Object[] array) {
            array[index] = value;
            return;
        }
        try {
            PUT.invokeExact(base(holder), layout(holder).offsets[index], value);
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object get(Object base, long offset) {
        try {
            return (Object) GET.invokeExact(base, offset);
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    private Object base(Object holder) {
        if (!(holder instanceof Class<?> type)) {
            return holder;
        }
        // HotSpot keeps the static fields in the class object itself.
        return type;
    }

    private Layout layout(Object holder) {
        return holder instanceof Class<?> type
                ? statics.computeIfAbsent(type, this::staticLayout)
                : instances.computeIfAbsent(holder.getClass(), this::instanceLayout);
    }

    private Layout staticLayout(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        collect(type, true, fields);
        return withHidden(layout(fields, STATIC_OFFSET, type));
    }

    /**
     * Any class has places where others can leave things, which not even reflection shows. A
     * plugin that uses them on a class of the server stays there as long as the class.
     */
    private static Layout withHidden(Layout layout) {
        int count = layout.offsets.length;
        int all = count + HIDDEN.size();
        Layout wider = new Layout(
                Arrays.copyOf(layout.offsets, all),
                Arrays.copyOf(layout.types, all),
                Arrays.copyOf(layout.names, all));
        for (int i = 0; i < HIDDEN.size(); i++) {
            try {
                wider.offsets[count + i] = (long) NAMED_OFFSET.invokeExact((Class<?>) Class.class, HIDDEN.get(i));
            } catch (Throwable e) {
                throw new IllegalStateException("This Java has no Class." + HIDDEN.get(i), e);
            }
            wider.types[count + i] = Object.class;
            wider.names[count + i] = HIDDEN.get(i);
        }
        return wider;
    }

    private Layout instanceLayout(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> level = type; level != null; level = level.getSuperclass()) {
            collect(level, false, fields);
        }
        return layout(fields, OFFSET, null);
    }

    private void collect(Class<?> type, boolean isStatic, List<Field> fields) {
        if (links.wouldLink(type)) {
            return;
        }
        try {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) == isStatic
                        && !field.getType().isPrimitive()) {
                    fields.add(field);
                }
            }
        } catch (LinkageError | RuntimeException e) {
            // A class whose optional dependency is missing cannot list its fields.
        }
    }

    private static Layout layout(List<Field> fields, MethodHandle offset, Class<?> owner) {
        if (fields.isEmpty()) {
            return EMPTY;
        }
        try {
            if (owner != null && (Object) STATIC_BASE.invokeExact(fields.getFirst()) != owner) {
                return EMPTY;
            }
            Layout layout = new Layout(
                    new long[fields.size()], new Class<?>[fields.size()], new String[fields.size()]);
            for (int i = 0; i < fields.size(); i++) {
                Field field = fields.get(i);
                layout.offsets[i] = (long) offset.invokeExact(field);
                layout.types[i] = field.getType();
                layout.names[i] = field.getName();
            }
            return layout;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
