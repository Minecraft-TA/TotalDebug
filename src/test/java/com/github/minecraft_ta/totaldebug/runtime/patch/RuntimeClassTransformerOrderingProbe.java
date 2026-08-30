package com.github.minecraft_ta.totaldebug.runtime.patch;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public final class RuntimeClassTransformerOrderingProbe {
    private RuntimeClassTransformerOrderingProbe() {
    }

    public static void main(String[] arguments) throws Exception {
        Instrumentation instrumentation = (Instrumentation) Class.forName(
                "com.github.minecraft_ta.totaldebug.agentbootstrap.AgentAccess"
        ).getMethod("instrumentation").invoke(null);
        String targetName = RuntimeClassTransformerOrderingProbe.class.getName() + "$Target";
        String targetInternalName = targetName.replace('.', '/');
        AtomicInteger loadTransformerCalls = new AtomicInteger();
        AtomicInteger capableTransformerCalls = new AtomicInteger();
        AtomicInteger lateTransformerCalls = new AtomicInteger();

        instrumentation.addTransformer(transformer(
                targetInternalName,
                1,
                2,
                loadTransformerCalls
        ), false);
        instrumentation.addTransformer(transformer(
                targetInternalName,
                2,
                3,
                capableTransformerCalls
        ), true);

        Class<?> target = Class.forName(targetName);
        try (RuntimeClassPatchService service = new RuntimeClassPatchService(instrumentation)) {
            instrumentation.addTransformer(transformer(
                    targetInternalName,
                    3,
                    4,
                    lateTransformerCalls
            ), true);

            List<RuntimeClassDescriptor> matches = service.findLoadedClasses(targetName);
            require(matches.size() == 1, "Expected exactly one target class");
            RuntimeClassSnapshot snapshot = service.readCurrent(matches.getFirst().id());
            int capturedValue = readValueConstant(snapshot.bytecode());
            int runtimeValue = (int) target.getMethod("value").invoke(target.getConstructor().newInstance());

            require(capturedValue == 4, "Captured value was " + capturedValue);
            require(runtimeValue == 4, "Runtime value was " + runtimeValue);
            require(loadTransformerCalls.get() == 1, "Load transformer was replayed");
            require(capableTransformerCalls.get() == 2, "Capable transformer call count was wrong");
            require(lateTransformerCalls.get() == 1, "Late transformer call count was wrong");
            require(
                    snapshot.provenance()
                            == RuntimeClassCaptureProvenance.RETRANSFORMED_AT_JAVA_TRANSFORMER_TAIL,
                    "Unexpected snapshot provenance"
            );

            byte[] replacement = replaceValueConstant(snapshot.bytecode(), 4, 5);
            RuntimeClassPatchTransaction transaction = service.replace(
                    snapshot.descriptor().id(),
                    snapshot.revision(),
                    snapshot.sha256(),
                    replacement
            );
            RuntimeClassSnapshot applied = service.readCurrent(snapshot.descriptor().id());
            int appliedRuntimeValue = (int) target.getMethod("value")
                    .invoke(target.getConstructor().newInstance());
            require(appliedRuntimeValue == 5, "Applied runtime value was " + appliedRuntimeValue);
            require(readValueConstant(applied.bytecode()) == 5, "Managed applied bytes were not authoritative");
            require(
                    applied.provenance() == RuntimeClassCaptureProvenance.TOTALDEBUG_REDEFINED,
                    "Applied provenance was wrong"
            );

            service.rollback(transaction.id());
            RuntimeClassSnapshot rolledBack = service.readCurrent(snapshot.descriptor().id());
            int rolledBackRuntimeValue = (int) target.getMethod("value")
                    .invoke(target.getConstructor().newInstance());
            require(rolledBackRuntimeValue == 4, "Rolled-back runtime value was " + rolledBackRuntimeValue);
            require(readValueConstant(rolledBack.bytecode()) == 4, "Managed rollback bytes were not authoritative");
            require(loadTransformerCalls.get() == 3, "Load transformer redefine call count was wrong");
            require(capableTransformerCalls.get() == 4, "Capable transformer final call count was wrong");
            require(lateTransformerCalls.get() == 3, "Late transformer final call count was wrong");
        }

        System.out.println("TOTALDEBUG_TRANSFORMER_ORDER_OK");
    }

    private static ClassFileTransformer transformer(
            String targetInternalName,
            int from,
            int to,
            AtomicInteger calls
    ) {
        return new ClassFileTransformer() {
            @Override
            public byte[] transform(
                    Module module,
                    ClassLoader loader,
                    String className,
                    Class<?> classBeingRedefined,
                    ProtectionDomain protectionDomain,
                    byte[] classfileBuffer
            ) {
                if (!targetInternalName.equals(className)) {
                    return null;
                }
                calls.incrementAndGet();
                return replaceValueConstant(classfileBuffer, from, to);
            }
        };
    }

    private static byte[] replaceValueConstant(byte[] bytecode, int from, int to) {
        ClassReader reader = new ClassReader(bytecode);
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(
                    int access,
                    String name,
                    String descriptor,
                    String signature,
                    String[] exceptions
            ) {
                MethodVisitor delegate = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!name.equals("value") || !descriptor.equals("()I")) {
                    return delegate;
                }
                return new MethodVisitor(Opcodes.ASM9, delegate) {
                    @Override
                    public void visitInsn(int opcode) {
                        int fromOpcode = Opcodes.ICONST_0 + from;
                        super.visitInsn(opcode == fromOpcode ? Opcodes.ICONST_0 + to : opcode);
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }

    private static int readValueConstant(byte[] bytecode) {
        int[] value = {-1};
        new ClassReader(bytecode).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(
                    int access,
                    String name,
                    String descriptor,
                    String signature,
                    String[] exceptions
            ) {
                if (!name.equals("value") || !descriptor.equals("()I")) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitInsn(int opcode) {
                        if (opcode >= Opcodes.ICONST_0 && opcode <= Opcodes.ICONST_5) {
                            value[0] = opcode - Opcodes.ICONST_0;
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return value[0];
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static class Target {
        public int value() {
            return 1;
        }
    }
}
