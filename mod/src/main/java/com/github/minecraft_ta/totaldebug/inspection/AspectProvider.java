package com.github.minecraft_ta.totaldebug.inspection;

/**
 * Contributes aspects to inspections of one kind of subject. A provider only contributes when it applies, so a
 * subject shows only the aspects it actually has.
 */
public interface AspectProvider<T extends ResolvedSubject> {
    /** A stable id, such as {@code minecraft:furnace}. */
    String id();

    Class<T> subjectType();

    /**
     * Whether the provider may read a client's copy of the world. Providers whose facts depend on state the client
     * is not sent should return false.
     */
    default boolean clientSafe() {
        return true;
    }

    boolean applies(T subject, InspectionContext context);

    void contribute(T subject, InspectionContext context, InspectionSink sink);
}
