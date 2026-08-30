package com.github.minecraft_ta.totaldebug.runtime.patch;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.ModuleVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.RecordComponentVisitor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

final class ClassSchemaValidator {
    private ClassSchemaValidator() {
    }

    static void requireCompatible(byte[] currentBytecode, byte[] replacementBytecode) {
        ClassSchema current = read(currentBytecode, "current");
        ClassSchema replacement = read(replacementBytecode, "replacement");

        requireEqual("class-file version", current.version(), replacement.version());
        requireEqual("class name", current.name(), replacement.name());
        requireEqual("class access", current.access(), replacement.access());
        requireEqual("generic signature", current.signature(), replacement.signature());
        requireEqual("superclass", current.superName(), replacement.superName());
        requireEqual("interfaces", current.interfaces(), replacement.interfaces());
        requireEqual("enclosing method", current.enclosingMethod(), replacement.enclosingMethod());
        requireEqual("nest host", current.nestHost(), replacement.nestHost());
        requireEqual("nest members", current.nestMembers(), replacement.nestMembers());
        requireEqual("permitted subclasses", current.permittedSubclasses(), replacement.permittedSubclasses());
        requireEqual("inner classes", current.innerClasses(), replacement.innerClasses());
        requireEqual("record components", current.recordComponents(), replacement.recordComponents());
        requireEqual("module declaration", current.module(), replacement.module());
        requireEqual("fields", current.fields(), replacement.fields());
        requireEqual("methods", current.methods(), replacement.methods());
    }

    private static ClassSchema read(byte[] bytecode, String label) {
        Objects.requireNonNull(bytecode, label + "Bytecode");
        SchemaVisitor visitor = new SchemaVisitor();
        try {
            new ClassReader(bytecode).accept(
                    visitor,
                    ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES
            );
        } catch (RuntimeException exception) {
            throw new RuntimeClassPatchException(
                    RuntimeClassFailureCode.INCOMPATIBLE_SCHEMA,
                    "Could not parse " + label + " class bytecode",
                    exception
            );
        }
        return visitor.schema();
    }

    private static void requireEqual(String part, Object current, Object replacement) {
        if (!Objects.equals(current, replacement)) {
            throw new RuntimeClassPatchException(
                    RuntimeClassFailureCode.INCOMPATIBLE_SCHEMA,
                    "Replacement changes " + part + ": current=" + current + ", replacement=" + replacement
            );
        }
    }

    private static final class SchemaVisitor extends ClassVisitor {
        private int version;
        private int access;
        private String name;
        private String signature;
        private String superName;
        private List<String> interfaces = List.of();
        private EnclosingMethod enclosingMethod;
        private String nestHost;
        private final List<String> nestMembers = new ArrayList<>();
        private final List<String> permittedSubclasses = new ArrayList<>();
        private final List<InnerClassSchema> innerClasses = new ArrayList<>();
        private final List<RecordComponentSchema> recordComponents = new ArrayList<>();
        private final List<FieldSchema> fields = new ArrayList<>();
        private final List<MethodSchema> methods = new ArrayList<>();
        private ModuleSchemaBuilder module;

        private SchemaVisitor() {
            super(Opcodes.ASM9);
        }

        @Override
        public void visit(
                int version,
                int access,
                String name,
                String signature,
                String superName,
                String[] interfaces
        ) {
            this.version = version;
            this.access = access;
            this.name = name;
            this.signature = signature;
            this.superName = superName;
            this.interfaces = List.copyOf(Arrays.asList(interfaces));
        }

        @Override
        public ModuleVisitor visitModule(String name, int access, String version) {
            this.module = new ModuleSchemaBuilder(name, access, version);
            return this.module;
        }

        @Override
        public void visitOuterClass(String owner, String name, String descriptor) {
            this.enclosingMethod = new EnclosingMethod(owner, name, descriptor);
        }

        @Override
        public void visitNestHost(String nestHost) {
            this.nestHost = nestHost;
        }

        @Override
        public void visitNestMember(String nestMember) {
            this.nestMembers.add(nestMember);
        }

        @Override
        public void visitPermittedSubclass(String permittedSubclass) {
            this.permittedSubclasses.add(permittedSubclass);
        }

        @Override
        public void visitInnerClass(String name, String outerName, String innerName, int access) {
            this.innerClasses.add(new InnerClassSchema(name, outerName, innerName, access));
        }

        @Override
        public RecordComponentVisitor visitRecordComponent(String name, String descriptor, String signature) {
            this.recordComponents.add(new RecordComponentSchema(name, descriptor, signature));
            return null;
        }

        @Override
        public FieldVisitor visitField(
                int access,
                String name,
                String descriptor,
                String signature,
                Object value
        ) {
            this.fields.add(new FieldSchema(access, name, descriptor, signature, value));
            return null;
        }

        @Override
        public MethodVisitor visitMethod(
                int access,
                String name,
                String descriptor,
                String signature,
                String[] exceptions
        ) {
            this.methods.add(new MethodSchema(
                    access,
                    name,
                    descriptor,
                    signature,
                    exceptions == null ? List.of() : List.copyOf(Arrays.asList(exceptions))
            ));
            return null;
        }

        private ClassSchema schema() {
            this.nestMembers.sort(Comparator.naturalOrder());
            this.permittedSubclasses.sort(Comparator.naturalOrder());
            this.innerClasses.sort(Comparator.comparing(InnerClassSchema::sortKey));
            this.recordComponents.sort(Comparator.comparing(RecordComponentSchema::sortKey));
            this.fields.sort(Comparator.comparing(FieldSchema::sortKey));
            this.methods.sort(Comparator.comparing(MethodSchema::sortKey));
            return new ClassSchema(
                    this.version,
                    this.access,
                    this.name,
                    this.signature,
                    this.superName,
                    this.interfaces,
                    this.enclosingMethod,
                    this.nestHost,
                    List.copyOf(this.nestMembers),
                    List.copyOf(this.permittedSubclasses),
                    List.copyOf(this.innerClasses),
                    List.copyOf(this.recordComponents),
                    this.module == null ? null : this.module.schema(),
                    List.copyOf(this.fields),
                    List.copyOf(this.methods)
            );
        }
    }

    private static final class ModuleSchemaBuilder extends ModuleVisitor {
        private final String name;
        private final int access;
        private final String version;
        private String mainClass;
        private final List<String> packages = new ArrayList<>();
        private final List<ModuleRequire> requires = new ArrayList<>();
        private final List<ModuleExport> exports = new ArrayList<>();
        private final List<ModuleExport> opens = new ArrayList<>();
        private final List<String> uses = new ArrayList<>();
        private final List<ModuleProvide> provides = new ArrayList<>();

        private ModuleSchemaBuilder(String name, int access, String version) {
            super(Opcodes.ASM9);
            this.name = name;
            this.access = access;
            this.version = version;
        }

        @Override
        public void visitMainClass(String mainClass) {
            this.mainClass = mainClass;
        }

        @Override
        public void visitPackage(String packaze) {
            this.packages.add(packaze);
        }

        @Override
        public void visitRequire(String module, int access, String version) {
            this.requires.add(new ModuleRequire(module, access, version));
        }

        @Override
        public void visitExport(String packaze, int access, String... modules) {
            this.exports.add(new ModuleExport(packaze, access, sorted(modules)));
        }

        @Override
        public void visitOpen(String packaze, int access, String... modules) {
            this.opens.add(new ModuleExport(packaze, access, sorted(modules)));
        }

        @Override
        public void visitUse(String service) {
            this.uses.add(service);
        }

        @Override
        public void visitProvide(String service, String... providers) {
            this.provides.add(new ModuleProvide(service, sorted(providers)));
        }

        private ModuleSchema schema() {
            this.packages.sort(Comparator.naturalOrder());
            this.requires.sort(Comparator.comparing(ModuleRequire::sortKey));
            this.exports.sort(Comparator.comparing(ModuleExport::sortKey));
            this.opens.sort(Comparator.comparing(ModuleExport::sortKey));
            this.uses.sort(Comparator.naturalOrder());
            this.provides.sort(Comparator.comparing(ModuleProvide::sortKey));
            return new ModuleSchema(
                    this.name,
                    this.access,
                    this.version,
                    this.mainClass,
                    List.copyOf(this.packages),
                    List.copyOf(this.requires),
                    List.copyOf(this.exports),
                    List.copyOf(this.opens),
                    List.copyOf(this.uses),
                    List.copyOf(this.provides)
            );
        }

        private static List<String> sorted(String[] values) {
            if (values == null) {
                return List.of();
            }
            return Arrays.stream(values).sorted().toList();
        }
    }

    private record ClassSchema(
            int version,
            int access,
            String name,
            String signature,
            String superName,
            List<String> interfaces,
            EnclosingMethod enclosingMethod,
            String nestHost,
            List<String> nestMembers,
            List<String> permittedSubclasses,
            List<InnerClassSchema> innerClasses,
            List<RecordComponentSchema> recordComponents,
            ModuleSchema module,
            List<FieldSchema> fields,
            List<MethodSchema> methods
    ) {
    }

    private record EnclosingMethod(String owner, String name, String descriptor) {
    }

    private record InnerClassSchema(String name, String outerName, String innerName, int access) {
        private String sortKey() {
            return String.valueOf(this.name) + '\0' + this.outerName + '\0' + this.innerName;
        }
    }

    private record RecordComponentSchema(String name, String descriptor, String signature) {
        private String sortKey() {
            return this.name + '\0' + this.descriptor;
        }
    }

    private record FieldSchema(int access, String name, String descriptor, String signature, Object value) {
        private String sortKey() {
            return this.name + '\0' + this.descriptor;
        }
    }

    private record MethodSchema(
            int access,
            String name,
            String descriptor,
            String signature,
            List<String> exceptions
    ) {
        private String sortKey() {
            return this.name + '\0' + this.descriptor;
        }
    }

    private record ModuleSchema(
            String name,
            int access,
            String version,
            String mainClass,
            List<String> packages,
            List<ModuleRequire> requires,
            List<ModuleExport> exports,
            List<ModuleExport> opens,
            List<String> uses,
            List<ModuleProvide> provides
    ) {
    }

    private record ModuleRequire(String module, int access, String version) {
        private String sortKey() {
            return this.module;
        }
    }

    private record ModuleExport(String packaze, int access, List<String> modules) {
        private String sortKey() {
            return this.packaze;
        }
    }

    private record ModuleProvide(String service, List<String> providers) {
        private String sortKey() {
            return this.service;
        }
    }
}
