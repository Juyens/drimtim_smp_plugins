package dev.drimtim.smphotplug;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;

/** What Java keeps for each class on behalf of others. They are caches: whoever needs one makes it again. */
final class ClassValues {

    static final Class<?> MAP;
    private static final Class<?> ENTRY;
    private static final MethodHandle KEY;
    private static final MethodHandle REMOVE;

    static {
        try {
            MAP = Class.forName("java.lang.ClassValue$ClassValueMap");
            ENTRY = Class.forName("java.lang.ClassValue$Entry");
            KEY = Memory.lookup().findVirtual(ENTRY, "classValueOrNull", MethodType.methodType(ClassValue.class));
            REMOVE = Memory.lookup()
                    .findVirtual(MAP, "removeAccess", MethodType.methodType(void.class, ClassValue.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private ClassValues() {}

    /** Goes to the map itself, as asking the owner of the value would run code of the plugin. */
    static boolean remove(Object map, Object entry) {
        if (!ENTRY.isInstance(entry)) {
            return false;
        }
        try {
            ClassValue<?> key = (ClassValue<?>) KEY.invoke(entry);
            if (key == null) {
                return false;
            }
            REMOVE.invoke(map, key);
            return true;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
