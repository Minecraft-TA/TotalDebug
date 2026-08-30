package com.github.minecraft_ta.totaldebug.runtime.patch;

import java.lang.instrument.ClassDefinition;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.ProtectionDomain;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class RuntimeClassPatchService implements AutoCloseable {
    private static final String BOOTSTRAP_CLASS_LOADER = "<bootstrap>";

    private final InstrumentationFacade instrumentation;
    private final RuntimeBytecodeObserver observer;
    private final Map<Class<?>, RuntimeClassId> idsByClass = new IdentityHashMap<>();
    private final Map<RuntimeClassId, Class<?>> classesById = new HashMap<>();
    private final Map<Class<?>, ManagedClass> managedClasses = new IdentityHashMap<>();
    private final Map<UUID, MutableTransaction> transactions = new HashMap<>();
    private boolean closed;

    public RuntimeClassPatchService(Instrumentation instrumentation) {
        this(new InstrumentationFacade.Jvm(Objects.requireNonNull(instrumentation, "instrumentation")));
    }

    RuntimeClassPatchService(InstrumentationFacade instrumentation) {
        this.instrumentation = Objects.requireNonNull(instrumentation, "instrumentation");
        if (!instrumentation.isRedefineClassesSupported()) {
            throw new IllegalArgumentException("The JVM does not support class redefinition");
        }
        if (!instrumentation.isRetransformClassesSupported()) {
            throw new IllegalArgumentException("The JVM does not support class retransformation");
        }
        this.observer = new RuntimeBytecodeObserver(this::markUnexpectedTransformation);
        instrumentation.addTransformer(this.observer, true);
    }

    public synchronized List<RuntimeClassDescriptor> findLoadedClasses(String binaryName) {
        requireOpen();
        if (binaryName == null || binaryName.isBlank()) {
            throw new IllegalArgumentException("binaryName must not be blank");
        }

        List<RuntimeClassDescriptor> matches = new ArrayList<>();
        for (Class<?> type : this.instrumentation.getAllLoadedClasses()) {
            if (type.getName().equals(binaryName)) {
                matches.add(descriptor(type));
            }
        }
        return List.copyOf(matches);
    }

    public synchronized RuntimeClassSnapshot capture(RuntimeClassId classId) {
        requireOpen();
        Class<?> type = requireClass(classId);
        requireModifiable(type);

        ManagedClass existing = this.managedClasses.get(type);
        if (existing != null && existing.latestTransactionId != null) {
            throw new RuntimeClassPatchException(
                    "Cannot recapture " + type.getName() + " while transaction "
                            + existing.latestTransactionId + " is applied"
            );
        }

        this.observer.beginCapture(type);
        byte[] captured;
        try {
            this.instrumentation.retransformClasses(type);
            captured = this.observer.finishCapture(type);
        } catch (Throwable throwable) {
            this.observer.cancel(type);
            throw operationFailure("capture", type, throwable);
        }

        ManagedClass managed = new ManagedClass(captured, sha256(captured));
        this.managedClasses.put(type, managed);
        return snapshot(type, managed);
    }

    public synchronized RuntimeClassPatchTransaction replace(
            RuntimeClassId classId,
            String expectedCurrentSha256,
            byte[] replacementBytecode
    ) {
        requireOpen();
        Class<?> type = requireClass(classId);
        requireModifiable(type);
        ManagedClass managed = requireManaged(type);
        requireClean(type, managed);
        requireExpectedHash(type, managed, expectedCurrentSha256);

        byte[] replacement = Objects.requireNonNull(replacementBytecode, "replacementBytecode").clone();
        ClassSchemaValidator.requireCompatible(managed.bytecode, replacement);

        String replacementSha256 = sha256(replacement);
        byte[] beforeBytecode = managed.bytecode.clone();
        String beforeSha256 = managed.sha256;
        redefine(type, replacement, "replace");

        if (managed.latestTransactionId != null) {
            MutableTransaction previous = this.transactions.get(managed.latestTransactionId);
            if (previous != null && previous.state == RuntimeClassPatchTransaction.State.APPLIED) {
                previous.state = RuntimeClassPatchTransaction.State.SUPERSEDED;
            }
        }

        MutableTransaction transaction = new MutableTransaction(
                UUID.randomUUID(),
                classId,
                beforeSha256,
                replacementSha256,
                beforeBytecode,
                replacement,
                Instant.now(),
                RuntimeClassPatchTransaction.State.APPLIED
        );
        this.transactions.put(transaction.id, transaction);
        managed.bytecode = replacement;
        managed.sha256 = replacementSha256;
        managed.latestTransactionId = transaction.id;
        return transaction.snapshot();
    }

    public synchronized RuntimeClassPatchTransaction rollback(UUID transactionId) {
        requireOpen();
        MutableTransaction transaction = this.transactions.get(
                Objects.requireNonNull(transactionId, "transactionId")
        );
        if (transaction == null) {
            throw new RuntimeClassPatchException("Unknown runtime class patch transaction " + transactionId);
        }
        if (transaction.state != RuntimeClassPatchTransaction.State.APPLIED) {
            throw new RuntimeClassPatchException(
                    "Transaction " + transactionId + " is " + transaction.state + " and cannot be rolled back"
            );
        }

        Class<?> type = requireClass(transaction.classId);
        ManagedClass managed = requireManaged(type);
        requireClean(type, managed);
        if (!transactionId.equals(managed.latestTransactionId)) {
            throw new RuntimeClassPatchException(
                    "Transaction " + transactionId + " is not the latest applied transaction for " + type.getName()
            );
        }
        if (!transaction.afterSha256.equals(managed.sha256)) {
            throw new RuntimeClassPatchException(
                    "Cannot roll back " + transactionId + ": managed class hash is " + managed.sha256
                            + ", expected " + transaction.afterSha256
            );
        }

        ClassSchemaValidator.requireCompatible(managed.bytecode, transaction.beforeBytecode);
        redefine(type, transaction.beforeBytecode, "rollback");

        managed.bytecode = transaction.beforeBytecode.clone();
        managed.sha256 = transaction.beforeSha256;
        managed.latestTransactionId = null;
        transaction.state = RuntimeClassPatchTransaction.State.ROLLED_BACK;
        return transaction.snapshot();
    }

    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        this.observer.close();
        this.instrumentation.removeTransformer(this.observer);
    }

    private void redefine(Class<?> type, byte[] replacement, String operation) {
        this.observer.beginRedefinition(type, replacement);
        try {
            this.instrumentation.redefineClasses(new ClassDefinition(type, replacement));
            this.observer.finishRedefinition(type);
        } catch (Throwable throwable) {
            this.observer.cancel(type);
            throw operationFailure(operation, type, throwable);
        }
    }

    private RuntimeClassDescriptor descriptor(Class<?> type) {
        RuntimeClassId id = this.idsByClass.computeIfAbsent(type, ignored -> {
            RuntimeClassId created = RuntimeClassId.create();
            this.classesById.put(created, type);
            return created;
        });
        ClassLoader loader = type.getClassLoader();
        Module module = type.getModule();
        return new RuntimeClassDescriptor(
                id,
                type.getName(),
                loader == null ? BOOTSTRAP_CLASS_LOADER : loader.getClass().getName(),
                loader == null ? 0 : System.identityHashCode(loader),
                module.isNamed() ? module.getName() : null,
                codeSource(type),
                this.instrumentation.isModifiableClass(type)
        );
    }

    private RuntimeClassSnapshot snapshot(Class<?> type, ManagedClass managed) {
        return new RuntimeClassSnapshot(descriptor(type), managed.bytecode, managed.sha256);
    }

    private Class<?> requireClass(RuntimeClassId classId) {
        Class<?> type = this.classesById.get(Objects.requireNonNull(classId, "classId"));
        if (type == null) {
            throw new RuntimeClassPatchException("Unknown runtime class ID " + classId.value());
        }
        return type;
    }

    private ManagedClass requireManaged(Class<?> type) {
        ManagedClass managed = this.managedClasses.get(type);
        if (managed == null) {
            throw new RuntimeClassPatchException(type.getName() + " must be captured before it can be replaced");
        }
        return managed;
    }

    private void requireModifiable(Class<?> type) {
        if (!this.instrumentation.isModifiableClass(type)) {
            throw new RuntimeClassPatchException(type.getName() + " is not modifiable in this JVM");
        }
    }

    private static void requireClean(Class<?> type, ManagedClass managed) {
        if (managed.dirty) {
            throw new RuntimeClassPatchException(
                    type.getName() + " changed outside TotalDebug and must be recaptured"
            );
        }
    }

    private static void requireExpectedHash(
            Class<?> type,
            ManagedClass managed,
            String expectedCurrentSha256
    ) {
        Objects.requireNonNull(expectedCurrentSha256, "expectedCurrentSha256");
        if (!managed.sha256.equalsIgnoreCase(expectedCurrentSha256)) {
            throw new RuntimeClassPatchException(
                    "Stale replacement for " + type.getName() + ": managed class hash is " + managed.sha256
                            + ", expected " + expectedCurrentSha256
            );
        }
    }

    private synchronized void markUnexpectedTransformation(Class<?> type) {
        ManagedClass managed = this.managedClasses.get(type);
        if (managed != null) {
            managed.dirty = true;
        }
    }

    private void requireOpen() {
        if (this.closed) {
            throw new IllegalStateException("RuntimeClassPatchService is closed");
        }
    }

    private static String codeSource(Class<?> type) {
        try {
            ProtectionDomain domain = type.getProtectionDomain();
            CodeSource source = domain == null ? null : domain.getCodeSource();
            return source == null || source.getLocation() == null
                    ? null
                    : source.getLocation().toExternalForm();
        } catch (SecurityException ignored) {
            return null;
        }
    }

    private static String sha256(byte[] bytecode) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytecode));
        } catch (NoSuchAlgorithmException exception) {
            throw new AssertionError("SHA-256 is required by the Java runtime", exception);
        }
    }

    private static RuntimeClassPatchException operationFailure(
            String operation,
            Class<?> type,
            Throwable throwable
    ) {
        if (throwable instanceof RuntimeClassPatchException patchException) {
            return patchException;
        }
        return new RuntimeClassPatchException(
                "Could not " + operation + " runtime class " + type.getName(),
                throwable
        );
    }

    private static final class ManagedClass {
        private byte[] bytecode;
        private String sha256;
        private UUID latestTransactionId;
        private boolean dirty;

        private ManagedClass(byte[] bytecode, String sha256) {
            this.bytecode = bytecode.clone();
            this.sha256 = sha256;
        }
    }

    private static final class MutableTransaction {
        private final UUID id;
        private final RuntimeClassId classId;
        private final String beforeSha256;
        private final String afterSha256;
        private final byte[] beforeBytecode;
        private final byte[] afterBytecode;
        private final Instant createdAt;
        private RuntimeClassPatchTransaction.State state;

        private MutableTransaction(
                UUID id,
                RuntimeClassId classId,
                String beforeSha256,
                String afterSha256,
                byte[] beforeBytecode,
                byte[] afterBytecode,
                Instant createdAt,
                RuntimeClassPatchTransaction.State state
        ) {
            this.id = id;
            this.classId = classId;
            this.beforeSha256 = beforeSha256;
            this.afterSha256 = afterSha256;
            this.beforeBytecode = beforeBytecode.clone();
            this.afterBytecode = afterBytecode.clone();
            this.createdAt = createdAt;
            this.state = state;
        }

        private RuntimeClassPatchTransaction snapshot() {
            return new RuntimeClassPatchTransaction(
                    this.id,
                    this.classId,
                    this.beforeSha256,
                    this.afterSha256,
                    this.beforeBytecode,
                    this.afterBytecode,
                    this.createdAt,
                    this.state
            );
        }
    }

    private static final class RuntimeBytecodeObserver implements ClassFileTransformer {
        private final java.util.function.Consumer<Class<?>> unexpectedTransformation;
        private Operation operation;
        private boolean closed;

        private RuntimeBytecodeObserver(java.util.function.Consumer<Class<?>> unexpectedTransformation) {
            this.unexpectedTransformation = unexpectedTransformation;
        }

        @Override
        public byte[] transform(
                Module module,
                ClassLoader loader,
                String className,
                Class<?> classBeingRedefined,
                ProtectionDomain protectionDomain,
                byte[] classfileBuffer
        ) {
            if (classBeingRedefined == null) {
                return null;
            }

            synchronized (this) {
                if (this.closed) {
                    return null;
                }
                if (this.operation != null && this.operation.type == classBeingRedefined) {
                    this.operation.observed = classfileBuffer.clone();
                    return this.operation.replacement == null
                            ? null
                            : this.operation.replacement.clone();
                }
            }

            this.unexpectedTransformation.accept(classBeingRedefined);
            return null;
        }

        private synchronized void beginCapture(Class<?> type) {
            begin(new Operation(type, null));
        }

        private synchronized byte[] finishCapture(Class<?> type) {
            Operation completed = requireOperation(type);
            this.operation = null;
            if (completed.observed == null) {
                throw new RuntimeClassPatchException(
                        "The runtime bytecode transformer did not observe capture of " + type.getName()
                );
            }
            return completed.observed.clone();
        }

        private synchronized void beginRedefinition(Class<?> type, byte[] replacement) {
            begin(new Operation(type, replacement.clone()));
        }

        private synchronized void finishRedefinition(Class<?> type) {
            Operation completed = requireOperation(type);
            this.operation = null;
            if (completed.observed == null) {
                throw new RuntimeClassPatchException(
                        "The runtime bytecode transformer did not observe redefinition of " + type.getName()
                );
            }
        }

        private synchronized void cancel(Class<?> type) {
            if (this.operation != null && this.operation.type == type) {
                this.operation = null;
            }
        }

        private synchronized void close() {
            this.closed = true;
            this.operation = null;
        }

        private void begin(Operation operation) {
            if (this.closed) {
                throw new IllegalStateException("Runtime bytecode observer is closed");
            }
            if (this.operation != null) {
                throw new IllegalStateException("Another runtime bytecode operation is already active");
            }
            this.operation = operation;
        }

        private Operation requireOperation(Class<?> type) {
            if (this.operation == null || this.operation.type != type) {
                throw new IllegalStateException("No runtime bytecode operation is active for " + type.getName());
            }
            return this.operation;
        }

        private static final class Operation {
            private final Class<?> type;
            private final byte[] replacement;
            private byte[] observed;

            private Operation(Class<?> type, byte[] replacement) {
                this.type = type;
                this.replacement = replacement;
            }
        }
    }
}
