package com.github.minecraft_ta.totaldebug.runtime.patch;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

final class RuntimePatchTestBytecode {
    private RuntimePatchTestBytecode() {
    }

    static byte[] classWithValueMethod(Class<?> type, int value) {
        return classWithValueMethod(type.getName().replace('.', '/'), value, false, false);
    }

    static byte[] classWithValueMethod(
            String internalName,
            int value,
            boolean addField,
            boolean addMethod
    ) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(
                Opcodes.V17,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
                internalName,
                null,
                "java/lang/Object",
                null
        );

        MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(1, 1);
        constructor.visitEnd();

        MethodVisitor valueMethod = writer.visitMethod(Opcodes.ACC_PUBLIC, "value", "()I", null, null);
        valueMethod.visitCode();
        pushInteger(valueMethod, value);
        valueMethod.visitInsn(Opcodes.IRETURN);
        valueMethod.visitMaxs(1, 1);
        valueMethod.visitEnd();

        if (addField) {
            writer.visitField(Opcodes.ACC_PRIVATE, "extra", "I", null, null).visitEnd();
        }
        if (addMethod) {
            MethodVisitor extraMethod = writer.visitMethod(Opcodes.ACC_PUBLIC, "extra", "()I", null, null);
            extraMethod.visitCode();
            extraMethod.visitInsn(Opcodes.ICONST_0);
            extraMethod.visitInsn(Opcodes.IRETURN);
            extraMethod.visitMaxs(1, 1);
            extraMethod.visitEnd();
        }

        writer.visitEnd();
        return writer.toByteArray();
    }

    private static void pushInteger(MethodVisitor visitor, int value) {
        if (value >= -1 && value <= 5) {
            visitor.visitInsn(Opcodes.ICONST_0 + value);
        } else {
            visitor.visitLdcInsn(value);
        }
    }
}
