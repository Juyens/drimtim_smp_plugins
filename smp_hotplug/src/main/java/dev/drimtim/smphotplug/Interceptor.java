package dev.drimtim.smphotplug;

import dev.drimtim.smphotplug.bridge.PluginWork;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Changes the code of a plugin, in memory and while it loads, so that the work it starts goes
 * through {@link PluginWork}. Its jar stays as it is.
 *
 * <p>It only adds calls between instructions, so what the plugin does and gets stays the same.
 */
final class Interceptor {

    private static final String BRIDGE = Type.getInternalName(PluginWork.class);
    private static final Set<String> POOLS = Set.of(
            "java/util/concurrent/ThreadPoolExecutor",
            "java/util/concurrent/ScheduledThreadPoolExecutor",
            "java/util/concurrent/ForkJoinPool",
            "java/util/Timer");

    private Interceptor() {}

    /** Returns the same array when there is nothing to change. */
    static byte[] change(byte[] code, String plugin) {
        ClassReader reader = new ClassReader(code);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        boolean[] isChanged = new boolean[1];
        reader.accept(
                new ClassVisitor(Opcodes.ASM9, writer) {
                    @Override
                    public MethodVisitor visitMethod(
                            int access, String name, String type, String signature, String[] exceptions) {
                        MethodVisitor method = super.visitMethod(access, name, type, signature, exceptions);
                        return new Calls(method, plugin, isChanged);
                    }
                },
                0);
        return isChanged[0] ? writer.toByteArray() : code;
    }

    private static final class Calls extends MethodVisitor {

        private final String plugin;
        private final boolean[] isChanged;
        // Of each object being made, whether the code keeps it after its constructor.
        private final Deque<String> kept = new ArrayDeque<>();
        private String justMade;

        private Calls(MethodVisitor next, String plugin, boolean[] isChanged) {
            super(Opcodes.ASM9, next);
            this.plugin = plugin;
            this.isChanged = isChanged;
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            super.visitTypeInsn(opcode, type);
            justMade = opcode == Opcodes.NEW && POOLS.contains(type) ? type : null;
        }

        @Override
        public void visitInsn(int opcode) {
            super.visitInsn(opcode);
            if (justMade != null && opcode == Opcodes.DUP) {
                kept.push(justMade);
            }
            justMade = null;
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String type, boolean isInterface) {
            justMade = null;
            if (opcode == Opcodes.INVOKEVIRTUAL
                    && owner.equals("java/lang/Thread")
                    && name.equals("start")
                    && type.equals("()V")) {
                bridge(name, "(Ljava/lang/Thread;Ljava/lang/String;)V");
                return;
            }
            if (owner.equals("java/util/concurrent/CompletableFuture") && name.equals("delayedExecutor")) {
                bridge(name, type.replace(")", "Ljava/lang/String;)"));
                return;
            }
            super.visitMethodInsn(opcode, owner, name, type, isInterface);
            boolean isPool = name.equals("<init>") && !kept.isEmpty() && kept.peek().equals(owner);
            if (isPool) {
                kept.pop();
            }
            if (isPool || isMaker(owner, name, type)) {
                super.visitInsn(Opcodes.DUP);
                bridge("made", "(Ljava/lang/Object;Ljava/lang/String;)V");
            }
        }

        private void bridge(String name, String type) {
            super.visitLdcInsn(plugin);
            super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, name, type, false);
            isChanged[0] = true;
        }

        private static boolean isMaker(String owner, String name, String type) {
            return switch (owner) {
                case "java/util/concurrent/Executors" -> name.startsWith("new") && type.endsWith("ExecutorService;");
                case "java/sql/DriverManager" -> name.equals("getConnection");
                case "java/sql/Driver" -> name.equals("connect");
                case "java/net/http/HttpClient" -> name.equals("newHttpClient");
                case "java/net/http/HttpClient$Builder" -> name.equals("build");
                default -> false;
            };
        }
    }
}
