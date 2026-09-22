package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Identifies one inspectable thing. The canonical text form is the navigation key, the copied reference and the
 * value carried by every request, so parsing is strict and {@link #format()} round-trips exactly.
 */
public sealed interface SubjectRef {
    int MAX_TEXT_LENGTH = 12_288;
    int MAX_ENCODED_COMPONENTS = 8_192;

    SubjectKind kind();

    String format();

    static SubjectRef parse(String text) {
        Objects.requireNonNull(text, "text");
        if (text.isEmpty() || text.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("Subject reference length is outside 1.." + MAX_TEXT_LENGTH);
        }
        String[] parts = text.split(" ", -1);
        SubjectRef subject = switch (parts[0]) {
            case "block" -> {
                expect(parts, 5, text);
                yield new Block(BlockLocation.parse(parts, 1));
            }
            case "face" -> {
                expect(parts, 6, text);
                yield new Face(BlockLocation.parse(parts, 1), BlockSide.parse(parts[5]));
            }
            case "entity" -> {
                expect(parts, 2, text);
                yield new Entity(parseUuid(parts[1]));
            }
            case "stack" -> parseStack(parts, text);
            case "item" -> {
                expect(parts, 2, text);
                yield new ItemType(parts[1]);
            }
            case "recipe" -> {
                expect(parts, 2, text);
                yield new Recipe(parts[1]);
            }
            case "tag" -> {
                expect(parts, 3, text);
                yield new Tag(parts[1], parts[2]);
            }
            default -> throw new IllegalArgumentException("Unknown subject kind: " + parts[0]);
        };
        if (!subject.format().equals(text)) {
            throw new IllegalArgumentException("Subject reference is not canonical: " + text);
        }
        return subject;
    }

    private static SubjectRef parseStack(String[] parts, String text) {
        if (parts.length < 2) {
            throw new IllegalArgumentException("Stack reference has no location: " + text);
        }
        return switch (parts[1]) {
            case "hand" -> {
                expect(parts, 3, text);
                yield new HandStack(Hand.parse(parts[2]));
            }
            case "player" -> {
                expect(parts, 3, text);
                yield new PlayerSlotStack(parseInt(parts[2]));
            }
            case "menu" -> {
                expect(parts, 4, text);
                yield new MenuSlotStack(parseInt(parts[2]), parseInt(parts[3]));
            }
            case "block" -> {
                expect(parts, 7, text);
                yield new BlockSlotStack(BlockLocation.parse(parts, 2), parseInt(parts[6]));
            }
            case "detached" -> {
                expect(parts, 5, text);
                yield new DetachedStack(parts[2], parseInt(parts[3]), parts[4]);
            }
            default -> throw new IllegalArgumentException("Unknown stack location: " + parts[1]);
        };
    }

    private static void expect(String[] parts, int count, String text) {
        if (parts.length != count) {
            throw new IllegalArgumentException("Malformed subject reference: " + text);
        }
    }

    private static int parseInt(String text) {
        if (!text.matches("-?(0|[1-9][0-9]{0,9})")) {
            throw new IllegalArgumentException("Invalid integer: " + text);
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid integer: " + text, exception);
        }
    }

    private static UUID parseUuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid entity UUID: " + text, exception);
        }
    }

    enum SubjectKind {
        BLOCK,
        FACE,
        ENTITY,
        STACK,
        ITEM,
        RECIPE,
        TAG
    }

    enum BlockSide {
        DOWN,
        UP,
        NORTH,
        SOUTH,
        WEST,
        EAST;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static BlockSide parse(String id) {
            for (BlockSide side : values()) {
                if (side.id().equals(id)) {
                    return side;
                }
            }
            throw new IllegalArgumentException("Unknown block side: " + id);
        }
    }

    enum Hand {
        MAIN,
        OFF;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Hand parse(String id) {
            for (Hand hand : values()) {
                if (hand.id().equals(id)) {
                    return hand;
                }
            }
            throw new IllegalArgumentException("Unknown hand: " + id);
        }
    }

    /** A block position in one dimension. */
    record BlockLocation(String dimension, int x, int y, int z) {
        public static final int MAX_COORDINATE = 30_000_000;

        public BlockLocation {
            Ids.requireResourceId(dimension, "dimension");
            if (Math.abs((long) x) > MAX_COORDINATE || Math.abs((long) y) > MAX_COORDINATE
                    || Math.abs((long) z) > MAX_COORDINATE) {
                throw new IllegalArgumentException("Block position is outside the world bounds");
            }
        }

        static BlockLocation parse(String[] parts, int offset) {
            return new BlockLocation(parts[offset], parseInt(parts[offset + 1]),
                    parseInt(parts[offset + 2]), parseInt(parts[offset + 3]));
        }

        public String format() {
            return this.dimension + " " + this.x + " " + this.y + " " + this.z;
        }

        public String coordinates() {
            return this.x + " " + this.y + " " + this.z;
        }
    }

    record Block(BlockLocation location) implements SubjectRef {
        public Block {
            Objects.requireNonNull(location, "location");
        }

        @Override
        public SubjectKind kind() {
            return SubjectKind.BLOCK;
        }

        @Override
        public String format() {
            return "block " + this.location.format();
        }

        public Face face(BlockSide side) {
            return new Face(this.location, side);
        }
    }

    record Face(BlockLocation location, BlockSide side) implements SubjectRef {
        public Face {
            Objects.requireNonNull(location, "location");
            Objects.requireNonNull(side, "side");
        }

        @Override
        public SubjectKind kind() {
            return SubjectKind.FACE;
        }

        @Override
        public String format() {
            return "face " + this.location.format() + " " + this.side.id();
        }

        public Block block() {
            return new Block(this.location);
        }
    }

    record Entity(UUID uuid) implements SubjectRef {
        public Entity {
            Objects.requireNonNull(uuid, "uuid");
        }

        @Override
        public SubjectKind kind() {
            return SubjectKind.ENTITY;
        }

        @Override
        public String format() {
            return "entity " + this.uuid;
        }
    }

    /** A particular item stack, identified by where it currently is. */
    sealed interface StackRef extends SubjectRef {
        @Override
        default SubjectKind kind() {
            return SubjectKind.STACK;
        }
    }

    record HandStack(Hand hand) implements StackRef {
        public HandStack {
            Objects.requireNonNull(hand, "hand");
        }

        @Override
        public String format() {
            return "stack hand " + this.hand.id();
        }
    }

    /** A slot of the requesting player's own inventory, using inventory slot numbering. */
    record PlayerSlotStack(int slot) implements StackRef {
        public PlayerSlotStack {
            Ids.requireSlot(slot);
        }

        @Override
        public String format() {
            return "stack player " + this.slot;
        }
    }

    /** A slot of the requesting player's currently open menu. */
    record MenuSlotStack(int containerId, int slot) implements StackRef {
        public MenuSlotStack {
            if (containerId < 0) {
                throw new IllegalArgumentException("Container id must not be negative");
            }
            Ids.requireSlot(slot);
        }

        @Override
        public String format() {
            return "stack menu " + this.containerId + " " + this.slot;
        }
    }

    /** A slot of a placed block's internal inventory. */
    record BlockSlotStack(BlockLocation location, int slot) implements StackRef {
        public BlockSlotStack {
            Objects.requireNonNull(location, "location");
            Ids.requireSlot(slot);
        }

        @Override
        public String format() {
            return "stack block " + this.location.format() + " " + this.slot;
        }

        public Block block() {
            return new Block(this.location);
        }
    }

    /**
     * A stack without a world location, such as a JEI ingredient or creative tab entry. Its component patch is
     * carried as URL-safe Base64 of its SNBT text, or {@code -} when the stack has no changed components.
     */
    record DetachedStack(String itemId, int count, String encodedComponents) implements StackRef {
        public static final String NO_COMPONENTS = "-";
        private static final Pattern BASE64_URL = Pattern.compile("[A-Za-z0-9_-]+");

        public DetachedStack {
            Ids.requireResourceId(itemId, "item");
            if (count < 1 || count > 1_000_000) {
                throw new IllegalArgumentException("Stack count is outside 1..1000000");
            }
            Objects.requireNonNull(encodedComponents, "encodedComponents");
            if (encodedComponents.length() > MAX_ENCODED_COMPONENTS
                    || !encodedComponents.equals(NO_COMPONENTS) && !BASE64_URL.matcher(encodedComponents).matches()) {
                throw new IllegalArgumentException("Invalid encoded stack components");
            }
        }

        public static DetachedStack of(String itemId, int count, String componentsSnbt) {
            String encoded = componentsSnbt == null || componentsSnbt.isEmpty() || componentsSnbt.equals("{}")
                    ? NO_COMPONENTS
                    : Base64.getUrlEncoder().withoutPadding()
                            .encodeToString(componentsSnbt.getBytes(StandardCharsets.UTF_8));
            return new DetachedStack(itemId, count, encoded);
        }

        /** The component patch as SNBT, or an empty string when the stack has no changed components. */
        public String componentsSnbt() {
            if (this.encodedComponents.equals(NO_COMPONENTS)) {
                return "";
            }
            return new String(Base64.getUrlDecoder().decode(this.encodedComponents), StandardCharsets.UTF_8);
        }

        @Override
        public String format() {
            return "stack detached " + this.itemId + " " + this.count + " " + this.encodedComponents;
        }
    }

    record ItemType(String itemId) implements SubjectRef {
        public ItemType {
            Ids.requireResourceId(itemId, "item");
        }

        @Override
        public SubjectKind kind() {
            return SubjectKind.ITEM;
        }

        @Override
        public String format() {
            return "item " + this.itemId;
        }
    }

    record Recipe(String recipeId) implements SubjectRef {
        public Recipe {
            Ids.requireResourceId(recipeId, "recipe");
        }

        @Override
        public SubjectKind kind() {
            return SubjectKind.RECIPE;
        }

        @Override
        public String format() {
            return "recipe " + this.recipeId;
        }
    }

    record Tag(String registryId, String tagId) implements SubjectRef {
        public Tag {
            Ids.requireResourceId(registryId, "registry");
            Ids.requireResourceId(tagId, "tag");
        }

        @Override
        public SubjectKind kind() {
            return SubjectKind.TAG;
        }

        @Override
        public String format() {
            return "tag " + this.registryId + " " + this.tagId;
        }
    }

    /** Validation shared by the subject records. */
    final class Ids {
        private static final Pattern RESOURCE_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
        private static final int MAX_RESOURCE_ID = 256;
        private static final int MAX_SLOT = 65_535;

        private Ids() {
        }

        public static boolean isResourceId(String id) {
            return id != null && id.length() <= MAX_RESOURCE_ID && RESOURCE_ID.matcher(id).matches();
        }

        static void requireResourceId(String id, String name) {
            if (!isResourceId(id)) {
                throw new IllegalArgumentException("Invalid " + name + " id: " + id);
            }
        }

        static void requireSlot(int slot) {
            if (slot < 0 || slot > MAX_SLOT) {
                throw new IllegalArgumentException("Slot is outside 0.." + MAX_SLOT);
            }
        }
    }
}
