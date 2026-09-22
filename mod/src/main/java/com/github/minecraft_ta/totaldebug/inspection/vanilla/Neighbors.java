package com.github.minecraft_ta.totaldebug.inspection.vanilla;

import com.github.minecraft_ta.totaldebug.inspection.InspectionContext;
import com.github.minecraft_ta.totaldebug.inspection.ItemSummaries;
import com.github.minecraft_ta.totaldebug.inspection.Locations;
import com.github.minecraft_ta.totaldebug.inspection.LootGuard;
import com.github.minecraft_ta.totaldebug.inspection.ResolvedSubject;
import com.github.minecraft_ta.totaldebug.inspection.rules.VanillaFacts;
import com.github.minecraft_ta.totaldebug.protocol.inspection.EvidenceKind;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Tone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DropperBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import java.util.ArrayList;
import java.util.List;
import com.github.minecraft_ta.totaldebug.inspection.rules.StackState;
import com.github.minecraft_ta.totaldebug.inspection.rules.ProbeRules;
import java.util.Locale;

/**
 * Finds the vanilla actors that move items through a block's faces, and simulates what they would do now:
 * a hopper below pulls through the bottom face, a hopper or dropper facing the block pushes through the face it
 * touches. Other neighbors that expose items toward the block are listed without claiming they move anything.
 */
final class Neighbors {
    static final int MAX_CANDIDATES = 4;

    private Neighbors() {
    }

    enum Kind {
        PUSH("push"),
        PULL("pull"),
        DROP("drop"),
        EXPOSES("exposes");

        private final String key;

        Kind(String key) {
            this.key = key;
        }
    }

    /**
     * One relationship across a face of the inspected block. {@code face} is the inspected block's face.
     * {@code pull} is set for a pulling hopper; {@code inserts} for pushing actors.
     */
    record Connection(Direction face, Kind kind, BlockPos pos, String name, Link link, Fact fact,
                      TransferProbes.Pull pull, List<TransferProbes.Insert> inserts) {
        String factKey() {
            return Locations.sideName(this.face) + "." + this.kind.key;
        }

        String factPath() {
            return VanillaFacts.path(VanillaFacts.CONNECTIONS, factKey());
        }
    }

    record Scan(List<Connection> connections, List<Direction> unloaded) {
        Scan {
            connections = List.copyOf(connections);
            unloaded = List.copyOf(unloaded);
        }
    }

    static Scan scan(ResolvedSubject.Block block, InspectionContext context) {
        return context.memo("neighbors:" + block.pos().asLong(), () -> compute(block, context));
    }

    private static Scan compute(ResolvedSubject.Block block, InspectionContext context) {
        Level level = block.level();
        List<Connection> connections = new ArrayList<>();
        List<Direction> unloaded = new ArrayList<>();
        for (Direction face : Direction.values()) {
            BlockPos neighborPos = block.pos().relative(face);
            if (!level.isLoaded(neighborPos)) {
                unloaded.add(face);
                continue;
            }
            BlockState neighborState = level.getBlockState(neighborPos);
            BlockEntity neighbor = level.getBlockEntity(neighborPos);
            String name = neighborState.getBlock().getName().getString();
            Link link = Link.to(name, Locations.block(level, neighborPos));
            if (neighbor instanceof HopperBlockEntity hopper) {
                if (face == Direction.DOWN) {
                    connections.add(pull(block, hopper, neighborPos, name, link, context));
                }
                if (neighborState.getValue(HopperBlock.FACING) == face.getOpposite()) {
                    connections.add(push(block, face, Kind.PUSH, hopper, neighborPos, name, link, context));
                }
                continue;
            }
            if (neighbor instanceof DispenserBlockEntity dropper && neighborState.getBlock() instanceof DropperBlock
                    && neighborState.getValue(DropperBlock.FACING) == face.getOpposite()) {
                connections.add(push(block, face, Kind.DROP, dropper, neighborPos, name, link, context));
                continue;
            }
            if (neighbor != null && Exposure.items(level, neighborPos, face.getOpposite()) != null) {
                Fact fact = Fact.builder(Locations.sideName(face) + "." + Kind.EXPOSES.key,
                                capitalize(Locations.relative(face)) + ": " + name)
                        .value("Exposes items on its " + Locations.sideName(face.getOpposite()) + " face")
                        .link(link)
                        .build();
                connections.add(new Connection(face, Kind.EXPOSES, neighborPos, name, link, fact, null, List.of()));
            }
        }
        return new Scan(connections, unloaded);
    }

    private static Connection pull(ResolvedSubject.Block block, HopperBlockEntity hopper, BlockPos hopperPos,
                                   String name, Link link, InspectionContext context) {
        Level level = block.level();
        Fact.Builder fact = Fact.builder(Locations.sideName(Direction.DOWN) + "." + Kind.PULL.key, "Below: " + name)
                .evidence(EvidenceKind.DERIVED_RESULT)
                .link(link);
        IItemHandler source = Exposure.items(level, block.pos(), Direction.DOWN);
        TransferProbes.Pull pull;
        if (source == null) {
            fact.value("Pulls through the down face, which exposes no items").tone(Tone.MUTED);
            pull = new TransferProbes.Pull(true, false, -1, StackState.EMPTY,
                    ProbeRules.summarize(List.of()), true);
        } else if (LootGuard.blocksReads(level, hopperPos)) {
            fact.value("Pulls through the down face; not checked because the hopper's loot is not generated")
                    .tone(Tone.MUTED);
            pull = new TransferProbes.Pull(false, false, -1, StackState.EMPTY,
                    ProbeRules.summarize(List.of()), false);
        } else {
            pull = TransferProbes.pull(source, hopper, context);
            fact.value("Pulls through the down face: " + pull.describe())
                    .canonical("pull:" + (pull.checked() ? pull.possible() : "unchecked"))
                    .tone(!pull.checked() || pull.nothingToExtract() ? Tone.MUTED
                            : pull.possible() ? Tone.POSITIVE : Tone.NEGATIVE);
        }
        return new Connection(Direction.DOWN, Kind.PULL, hopperPos, name, link, fact.build(), pull, List.of());
    }

    private static Connection push(ResolvedSubject.Block block, Direction face, Kind kind, Container actor,
                                   BlockPos actorPos, String name, Link link, InspectionContext context) {
        Level level = block.level();
        String verb = kind == Kind.DROP ? "Drops into the " : "Pushes into the ";
        String suffix = kind == Kind.DROP ? " face when powered" : " face";
        Fact.Builder fact = Fact.builder(Locations.sideName(face) + "." + kind.key,
                        capitalize(Locations.relative(face)) + ": " + name)
                .evidence(EvidenceKind.DERIVED_RESULT)
                .link(link)
                .link(Link.to("This face", Locations.face(level, block.pos(), face)));
        IItemHandler target = Exposure.items(level, block.pos(), face);
        List<TransferProbes.Insert> inserts = new ArrayList<>();
        if (target == null) {
            fact.value(verb + Locations.sideName(face) + suffix + ", which exposes no items").tone(Tone.MUTED);
        } else if (LootGuard.blocksReads(level, actorPos)) {
            fact.value(verb + Locations.sideName(face) + suffix + "; not checked because its loot is not generated")
                    .tone(Tone.MUTED);
        } else {
            List<ItemStack> contents = new ArrayList<>(actor.getContainerSize());
            for (int slot = 0; slot < actor.getContainerSize(); slot++) {
                contents.add(actor.getItem(slot));
            }
            List<ItemStack> candidates = TransferProbes.candidates(contents, MAX_CANDIDATES);
            for (int index = 0; index < candidates.size(); index++) {
                TransferProbes.Insert insert = TransferProbes.insert(target, candidates.get(index), context);
                inserts.add(insert);
                fact.child(Fact.builder("item." + index, insert.candidate().name())
                        .value(insert.accepted() ? "accepted" : insert.describe())
                        .canonical(insert.candidate().itemId() + ":"
                                + (insert.checked() ? insert.summary().outcome() : "UNCHECKED"))
                        .evidence(EvidenceKind.DERIVED_RESULT)
                        .tone(!insert.checked() ? Tone.MUTED : insert.accepted() ? Tone.POSITIVE : Tone.NEGATIVE)
                        .build());
            }
            boolean any = inserts.stream().anyMatch(TransferProbes.Insert::accepted);
            String outcome = candidates.isEmpty()
                    ? "the " + name.toLowerCase(Locale.ROOT) + " is empty"
                    : any ? "accepted" : inserts.getFirst().candidate().name() + " " + inserts.getFirst().describe();
            fact.value(verb + Locations.sideName(face) + suffix + ": " + outcome)
                    .canonical(kind.key + ":" + (candidates.isEmpty() ? "empty" : any))
                    .tone(candidates.isEmpty() ? Tone.MUTED : any ? Tone.POSITIVE : Tone.NEGATIVE);
        }
        return new Connection(face, kind, actorPos, name, link, fact.build(), null, inserts);
    }

    static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    static String displayName(ItemStack stack) {
        return ItemSummaries.name(stack);
    }
}
