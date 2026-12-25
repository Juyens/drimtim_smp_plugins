package dev.drimtim.smphotplug;

import dev.drimtim.smphotplug.bridge.PluginWork;
import io.papermc.paper.plugin.configuration.PluginMeta;
import io.papermc.paper.plugin.entrypoint.classloader.ClassloaderBytecodeModifier;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodType;
import java.util.Set;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.craftbukkit.util.ApiVersion;
import org.bukkit.craftbukkit.util.Commodore;
import org.bukkit.craftbukkit.util.CraftMagicNumbers;

/** Puts the {@link Interceptor} where the server reads the code of plugins, one place for each kind. */
final class WorkTracking {

    private static final String BRIDGE = "dev.drimtim.smphotplug.bridge.PluginWork";

    private final String self;
    private final Logger logger;

    private WorkTracking(String self, Logger logger) {
        this.self = self;
        this.logger = logger;
    }

    /** Plugins whose code was already read by then stay as they are. */
    static void install(String self, Logger logger) throws IOException {
        // Before this class is used, or it would be the plugin's own instead of everyone's.
        for (String name : new String[] {BRIDGE + "$Made", BRIDGE + "$Later", BRIDGE}) {
            define(name, ServerPlugins.serverLoader());
        }
        WorkTracking tracking = new WorkTracking(self, logger);
        Memory memory = new Memory();
        put(memory, CraftMagicNumbers.INSTANCE, "commodore", tracking.new Classic(CraftMagicNumbers.INSTANCE.getCommodore()));
        Class<?> provider;
        try {
            provider = Class.forName(ClassloaderBytecodeModifier.class.getName() + "$Provider");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("This Paper build reads plugins in another way", e);
        }
        ClassloaderBytecodeModifier before = ClassloaderBytecodeModifier.bytecodeModifier();
        put(memory, provider, "INSTANCE", tracking.new Modern(before));
    }

    private static void define(String name, ClassLoader loader) throws IOException {
        String file = name.replace('.', '/') + ".class";
        try (InputStream in = WorkTracking.class.getClassLoader().getResourceAsStream(file)) {
            byte[] code = in.readAllBytes();
            Memory.lookup()
                    .findVirtual(
                            ClassLoader.class,
                            "defineClass",
                            MethodType.methodType(Class.class, String.class, byte[].class, int.class, int.class))
                    .invoke(loader, name, code, 0, code.length);
        } catch (IOException e) {
            throw e;
        } catch (Throwable e) {
            throw new IOException("Could not give " + name + " to the server", e);
        }
    }

    private static void put(Memory memory, Object holder, String field, Object value) {
        Object[] values = memory.values(holder);
        for (int i = 0; i < values.length; i++) {
            if (memory.name(holder, i).equals(field)) {
                memory.write(holder, i, value);
                return;
            }
        }
        throw new IllegalStateException("This Paper build has no " + field);
    }

    private byte[] change(byte[] code, String plugin) {
        // To change its own classes it would need them already.
        if (plugin.equals(self)) {
            return code;
        }
        try {
            return Interceptor.change(code, plugin);
        } catch (RuntimeException | LinkageError e) {
            // Better a plugin that is not followed than one that does not load.
            logger.log(Level.WARNING, "Could not follow a class of " + plugin, e);
            return code;
        }
    }

    private final class Classic extends Commodore {

        // The one of the server, which has its own settings.
        private final Commodore before;

        private Classic(Commodore before) {
            this.before = before;
        }

        @Override
        public void updateReroute(Predicate<String> isCompatible) {
            before.updateReroute(isCompatible);
        }

        @Override
        public byte[] convert(byte[] code, String plugin, ApiVersion version, Set<String> compatibilities) {
            return change(before.convert(code, plugin, version, compatibilities), plugin);
        }
    }

    private final class Modern implements ClassloaderBytecodeModifier {

        private final ClassloaderBytecodeModifier before;

        private Modern(ClassloaderBytecodeModifier before) {
            this.before = before;
        }

        @Override
        public byte[] modify(PluginMeta meta, byte[] code) {
            return change(before.modify(meta, code), meta.getName());
        }
    }
}
