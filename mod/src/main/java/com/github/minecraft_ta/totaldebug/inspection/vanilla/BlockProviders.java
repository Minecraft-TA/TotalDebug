package com.github.minecraft_ta.totaldebug.inspection.vanilla;

import com.github.minecraft_ta.totaldebug.inspection.AspectProvider;
import com.github.minecraft_ta.totaldebug.inspection.InspectionContext;
import com.github.minecraft_ta.totaldebug.inspection.InspectionLimits;
import com.github.minecraft_ta.totaldebug.inspection.InspectionSink;
import com.github.minecraft_ta.totaldebug.inspection.ItemSummaries;
import com.github.minecraft_ta.totaldebug.inspection.Locations;
import com.github.minecraft_ta.totaldebug.inspection.LootGuard;
import com.github.minecraft_ta.totaldebug.inspection.ResolvedSubject;
import com.github.minecraft_ta.totaldebug.inspection.rules.VanillaFacts;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.FactRole;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Notice;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Presentation;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Tone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.Property;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;

/** Providers for placed blocks and their faces. */
final class BlockProviders {
    private BlockProviders() {
    }

    /** Identity, block state, ticking status, light and redstone input of any block. */
    static final class BlockFacts implements AspectProvider<ResolvedSubject.Block> {
        @Override
        public String id() {
            return VanillaFacts.BLOCK;
        }

        @Override
        public Class<ResolvedSubject.Block> subjectType() {
            return ResolvedSubject.Block.class;
        }

        @Override
        public boolean applies(ResolvedSubject.Block subject, InspectionContext context) {
            return true;
        }

        @Override
        public void contribute(ResolvedSubject.Block block, InspectionContext context, InspectionSink sink) {
            Level level = block.level();
            BlockPos pos = block.pos();
            BlockState state = block.state();
            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.BLOCK, "Block", Presentation.FACTS);
            aspect.fact(Fact.of("id", "Block", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString()));
            aspect.fact(Fact.builder("position", "Position").value(Locations.describe(level, pos))
                    .role(FactRole.IDENTITY).build());
            aspect.fact(stateFact(state));
            if (block.blockEntity() != null) {
                aspect.fact(Fact.builder("block_entity", "Block entity")
                        .value(String.valueOf(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(block.blockEntity().getType())))
                        .build());
            }
            if (context.authoritative()) {
                boolean ticking = level.shouldTickBlocksAt(pos);
                aspect.fact(Fact.builder(VanillaFacts.TICKING, "Ticking")
                        .value(ticking ? "Yes" : "No: outside the simulation distance")
                        .tone(ticking ? Tone.NEUTRAL : Tone.NEGATIVE)
                        .build());
            }
            aspect.fact(Fact.of("light", "Light", "Block " + level.getBrightness(LightLayer.BLOCK, pos)
                    + " · sky " + level.getBrightness(LightLayer.SKY, pos)));
            aspect.fact(redstone(level, pos));
        }

        private static Fact stateFact(BlockState state) {
            Fact.Builder fact = Fact.builder("state", "State");
            StringJoiner summary = new StringJoiner(", ");
            for (Map.Entry<Property<?>, Comparable<?>> entry : state.getValues().entrySet()) {
                String name = entry.getKey().getName();
                String value = valueName(entry.getKey(), entry.getValue());
                summary.add(name + "=" + value);
                if (Fact.validKey("property." + name)) {
                    fact.child(Fact.of("property." + name, name, value));
                }
            }
            return fact.value(summary.length() == 0 ? "No properties" : summary.toString()).build();
        }

        @SuppressWarnings("unchecked")
        private static <T extends Comparable<T>> String valueName(Property<T> property, Comparable<?> value) {
            return property.getName((T) value);
        }
    }

    /** The strongest redstone signal reaching a block, with its side, when the surrounding area is loaded. */
    static Fact redstone(Level level, BlockPos pos) {
        Fact.Builder fact = Fact.builder(VanillaFacts.REDSTONE, "Redstone input");
        if (!Locations.areaLoaded(level, pos, 2)) {
            return fact.value("Not evaluated: a nearby chunk is not loaded").tone(Tone.MUTED).build();
        }
        Direction strongestSide = null;
        int strongest = 0;
        for (Direction direction : Direction.values()) {
            int signal = level.getSignal(pos.relative(direction), direction);
            if (signal > 0) {
                fact.child(Fact.of("side." + Locations.sideName(direction), Locations.sideName(direction),
                        Integer.toString(signal)));
            }
            if (signal > strongest) {
                strongest = signal;
                strongestSide = direction;
            }
        }
        if (strongestSide == null) {
            return fact.value("None").canonical("0").tone(Tone.MUTED).build();
        }
        return fact.value(strongest + " from " + Locations.sideName(strongestSide)).canonical(Integer.toString(strongest))
                .build();
    }

    /** {@code west (signal 15)} for the strongest powering side, or empty when unpowered or unknown. */
    static String poweredBy(Level level, BlockPos pos) {
        if (!Locations.areaLoaded(level, pos, 2)) {
            return "";
        }
        Direction strongestSide = null;
        int strongest = 0;
        for (Direction direction : Direction.values()) {
            int signal = level.getSignal(pos.relative(direction), direction);
            if (signal > strongest) {
                strongest = signal;
                strongestSide = direction;
            }
        }
        return strongestSide == null ? "" : Locations.sideName(strongestSide) + " (signal " + strongest + ")";
    }

    /** A container whose loot table has not been generated yet. */
    static final class PendingLoot implements AspectProvider<ResolvedSubject.Block> {
        @Override
        public String id() {
            return VanillaFacts.LOOT;
        }

        @Override
        public Class<ResolvedSubject.Block> subjectType() {
            return ResolvedSubject.Block.class;
        }

        @Override
        public boolean clientSafe() {
            return false;
        }

        @Override
        public boolean applies(ResolvedSubject.Block block, InspectionContext context) {
            return LootGuard.pendingLoot(block.level(), block.pos()).isPresent();
        }

        @Override
        public void contribute(ResolvedSubject.Block block, InspectionContext context, InspectionSink sink) {
            String table = LootGuard.pendingLoot(block.level(), block.pos()).orElseThrow();
            sink.aspect(VanillaFacts.LOOT, "Loot", Presentation.FACTS)
                    .fact(Fact.of("table", "Loot table", table))
                    .fact(Fact.builder("status", "Status")
                            .value("Not generated. Contents and transfer checks are skipped so that the inspection "
                                    + "does not generate it.")
                            .tone(Tone.MUTED)
                            .build());
        }
    }

    /** The internal slots of a block's container. */
    static final class Inventory implements AspectProvider<ResolvedSubject.Block> {
        @Override
        public String id() {
            return VanillaFacts.INVENTORY;
        }

        @Override
        public Class<ResolvedSubject.Block> subjectType() {
            return ResolvedSubject.Block.class;
        }

        @Override
        public boolean applies(ResolvedSubject.Block block, InspectionContext context) {
            return block.blockEntity() instanceof Container && !LootGuard.blocksReads(block.level(), block.pos());
        }

        @Override
        public void contribute(ResolvedSubject.Block block, InspectionContext context, InspectionSink sink) {
            Container container = (Container) block.blockEntity();
            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.INVENTORY, "Inventory", Presentation.SLOTS);
            int size = container.getContainerSize();
            SubjectRef.BlockLocation location = Locations.location(block.level(), block.pos());
            for (int slot = 0; slot < size && slot < InspectionLimits.MAX_SLOTS; slot++) {
                aspect.fact(slotFact(VanillaFacts.slotKey(slot), SlotLabels.label(block.blockEntity(), slot),
                        container.getItem(slot), new SubjectRef.BlockSlotStack(location, slot), context));
            }
            aspect.omitted(Math.max(0, size - InspectionLimits.MAX_SLOTS));
            BlockState state = block.state();
            if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                BlockPos partner = block.pos().relative(ChestBlock.getConnectedDirection(state));
                aspect.link(Link.to("Other half", Locations.block(block.level(), partner)));
            }
        }
    }

    static Fact slotFact(String key, String label, ItemStack stack, SubjectRef link, InspectionContext context) {
        Fact.Builder fact = Fact.builder(key, label)
                .value(ItemSummaries.describe(stack))
                .canonical(ItemSummaries.canonical(stack, context.registries()));
        if (stack.isEmpty()) {
            fact.tone(Tone.MUTED);
        } else {
            if (stack.getCount() >= stack.getMaxStackSize()) {
                fact.tag("full");
            }
            Map<String, Optional<String>> patch = ItemSummaries.patch(stack, context.registries());
            if (!patch.isEmpty()) {
                fact.child(Fact.of("components", "Changed components", String.join(", ", patch.keySet())));
            }
            fact.child(Fact.of("item", "Item", ItemSummaries.itemId(stack.getItem())));
        }
        if (link != null) {
            fact.link(Link.to("Open", link));
        }
        return fact.build();
    }

    /** What the block exposes to automation on each side, with simulated transfer checks. */
    static final class Automation implements AspectProvider<ResolvedSubject.Block> {
        private static final Direction[] SIDES_AND_INTERNAL = {
                Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null
        };

        @Override
        public String id() {
            return VanillaFacts.AUTOMATION;
        }

        @Override
        public Class<ResolvedSubject.Block> subjectType() {
            return ResolvedSubject.Block.class;
        }

        @Override
        public boolean clientSafe() {
            return false;
        }

        @Override
        public boolean applies(ResolvedSubject.Block block, InspectionContext context) {
            if (LootGuard.blocksReads(block.level(), block.pos())) {
                return false;
            }
            for (Direction side : SIDES_AND_INTERNAL) {
                if (Exposure.exposesAnything(block.level(), block.pos(), side)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void contribute(ResolvedSubject.Block block, InspectionContext context, InspectionSink sink) {
            List<Fact> faces = new ArrayList<>();
            for (Direction side : SIDES_AND_INTERNAL) {
                Link faceLink = side == null ? null : Link.to("Face", Locations.face(block.level(), block.pos(), side));
                Exposure.face(block.level(), block.pos(), block.state(), block.blockEntity(), side, context, true,
                        faceLink).ifPresent(faces::add);
            }
            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.AUTOMATION, "Automation", Presentation.FACES);
            collapseIdenticalSides(faces).forEach(aspect::fact);
        }
    }

    /**
     * Many blocks expose the same handler on every side. When all six sides are identical they become one row, so
     * the list shows only the sides that differ.
     */
    static List<Fact> collapseIdenticalSides(List<Fact> faces) {
        List<Fact> sides = faces.stream().filter(fact -> !fact.key().equals(Exposure.INTERNAL)).toList();
        if (sides.size() != 6) {
            return faces;
        }
        String first = sideContent(sides.getFirst());
        for (Fact side : sides) {
            if (!sideContent(side).equals(first)) {
                return faces;
            }
        }
        Fact template = sides.getFirst();
        List<Fact> collapsed = new ArrayList<>();
        collapsed.add(new Fact("all", "All sides", template.value(), template.canonical(), template.evidence(),
                template.role(), template.tone(), template.tag(), List.of(), template.children(),
                template.totalChildren()));
        faces.stream().filter(fact -> fact.key().equals(Exposure.INTERNAL)
                && !sideContent(fact).equals(first)).forEach(collapsed::add);
        return collapsed;
    }

    private static String sideContent(Fact fact) {
        StringBuilder content = new StringBuilder(fact.canonical());
        for (Fact child : fact.children()) {
            content.append('|').append(child.key()).append('=').append(sideContent(child));
        }
        return content.toString();
    }

    /** Neighbors that move items through this block's faces. */
    static final class Connections implements AspectProvider<ResolvedSubject.Block> {
        @Override
        public String id() {
            return VanillaFacts.CONNECTIONS;
        }

        @Override
        public Class<ResolvedSubject.Block> subjectType() {
            return ResolvedSubject.Block.class;
        }

        @Override
        public boolean clientSafe() {
            return false;
        }

        @Override
        public boolean applies(ResolvedSubject.Block block, InspectionContext context) {
            return true;
        }

        @Override
        public void contribute(ResolvedSubject.Block block, InspectionContext context, InspectionSink sink) {
            Neighbors.Scan scan = Neighbors.scan(block, context);
            if (!scan.connections().isEmpty()) {
                InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.CONNECTIONS, "Connections",
                        Presentation.CONNECTIONS);
                for (Neighbors.Connection connection : scan.connections()) {
                    aspect.fact(connection.fact());
                }
            }
            if (!scan.unloaded().isEmpty()) {
                StringJoiner sides = new StringJoiner(", ");
                scan.unloaded().forEach(side -> sides.add(Locations.relative(side)));
                sink.notice(Notice.info("Neighbors " + sides + " are in unloaded chunks and were not evaluated."));
            }
        }
    }

    /** One face: what it exposes, what lies across it and what acts on it. */
    static final class Face implements AspectProvider<ResolvedSubject.Face> {
        @Override
        public String id() {
            return VanillaFacts.FACE;
        }

        @Override
        public Class<ResolvedSubject.Face> subjectType() {
            return ResolvedSubject.Face.class;
        }

        @Override
        public boolean clientSafe() {
            return false;
        }

        @Override
        public boolean applies(ResolvedSubject.Face face, InspectionContext context) {
            return true;
        }

        @Override
        public void contribute(ResolvedSubject.Face face, InspectionContext context, InspectionSink sink) {
            ResolvedSubject.Block block = face.block();
            Level level = block.level();
            Direction side = face.side();
            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.FACE,
                    Exposure.label(side) + " face", Presentation.FACES);
            aspect.link(Link.to("Block", block.ref()));
            if (LootGuard.blocksReads(level, block.pos())) {
                aspect.fact(Fact.builder("exposure", "Exposure")
                        .value("Not read: the block's loot has not been generated").tone(Tone.MUTED).build());
            } else {
                aspect.fact(Exposure.face(level, block.pos(), block.state(), block.blockEntity(), side, context, true,
                        null).orElseGet(() -> Fact.builder(Exposure.key(side), Exposure.label(side))
                        .value("Exposes nothing on this side").tone(Tone.MUTED).build()));
            }
            BlockPos across = block.pos().relative(side);
            if (!level.isLoaded(across)) {
                aspect.fact(Fact.builder("across", "Across").value("Not evaluated: the chunk is not loaded")
                        .tone(Tone.MUTED).build());
            } else {
                BlockState neighborState = level.getBlockState(across);
                String name = neighborState.getBlock().getName().getString();
                Fact.Builder acrossFact = Fact.builder("across", "Across: " + name)
                        .link(Link.to(name, Locations.block(level, across)))
                        .link(Link.to("Its " + Locations.sideName(side.getOpposite()) + " face",
                                Locations.face(level, across, side.getOpposite())));
                Optional<Fact> exposure = LootGuard.blocksReads(level, across)
                        ? Optional.empty()
                        : Exposure.face(level, across, neighborState, level.getBlockEntity(across), side.getOpposite(),
                        context, false, null);
                acrossFact.value(exposure.map(fact -> "Its " + Locations.sideName(side.getOpposite()) + " face: "
                        + fact.value()).orElse("Exposes nothing toward this face"));
                aspect.fact(acrossFact.build());
            }
            for (Neighbors.Connection connection : Neighbors.scan(block, context).connections()) {
                if (connection.face() == side && connection.kind() != Neighbors.Kind.EXPOSES) {
                    aspect.fact(connection.fact());
                }
            }
        }
    }
}
