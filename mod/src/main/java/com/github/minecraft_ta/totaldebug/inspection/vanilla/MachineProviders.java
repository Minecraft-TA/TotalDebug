package com.github.minecraft_ta.totaldebug.inspection.vanilla;

import com.github.minecraft_ta.totaldebug.inspection.AspectProvider;
import com.github.minecraft_ta.totaldebug.inspection.InspectionContext;
import com.github.minecraft_ta.totaldebug.inspection.InspectionSink;
import com.github.minecraft_ta.totaldebug.inspection.ItemSummaries;
import com.github.minecraft_ta.totaldebug.inspection.Locations;
import com.github.minecraft_ta.totaldebug.inspection.LootGuard;
import com.github.minecraft_ta.totaldebug.inspection.ResolvedSubject;
import com.github.minecraft_ta.totaldebug.inspection.rules.ComponentDiff;
import com.github.minecraft_ta.totaldebug.inspection.rules.FurnaceDiagnoser;
import com.github.minecraft_ta.totaldebug.inspection.rules.FurnaceRules;
import com.github.minecraft_ta.totaldebug.inspection.rules.FurnaceRules.OutputAcceptance;
import com.github.minecraft_ta.totaldebug.inspection.rules.HopperDiagnoser;
import com.github.minecraft_ta.totaldebug.inspection.rules.ProbeRules.InsertOutcome;
import com.github.minecraft_ta.totaldebug.inspection.rules.StackState;
import com.github.minecraft_ta.totaldebug.inspection.rules.VanillaFacts;
import com.github.minecraft_ta.totaldebug.protocol.inspection.EvidenceKind;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.FactRole;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Presentation;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Tone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DropperBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Providers that explain vanilla machines using their known rules. */
final class MachineProviders {
    static final int DIAGNOSIS_PRIORITY = 100;

    private MachineProviders() {
    }

    /** Furnaces, blast furnaces and smokers. */
    static final class Furnace implements AspectProvider<ResolvedSubject.Block> {
        @Override
        public String id() {
            return VanillaFacts.FURNACE;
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
            return block.blockEntity() instanceof AbstractFurnaceBlockEntity;
        }

        @Override
        @SuppressWarnings("unchecked")
        public void contribute(ResolvedSubject.Block block, InspectionContext context, InspectionSink sink) {
            AbstractFurnaceBlockEntity furnace = (AbstractFurnaceBlockEntity) block.blockEntity();
            Level level = block.level();
            HolderLookup.Provider registries = context.registries();
            ItemStack input = furnace.getItem(0);
            ItemStack fuel = furnace.getItem(1);
            ItemStack output = furnace.getItem(2);
            RecipeType<AbstractCookingRecipe> recipeType = (RecipeType<AbstractCookingRecipe>) furnace.recipeType;
            String recipeTypeId = String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipeType));
            String recipeTypeName = recipeTypeId.substring(recipeTypeId.indexOf(':') + 1);

            SingleRecipeInput recipeInput = new SingleRecipeInput(input);
            Optional<RecipeHolder<AbstractCookingRecipe>> recipe = input.isEmpty()
                    ? Optional.empty()
                    : level.getRecipeManager().getRecipeFor(recipeType, recipeInput, level);
            ItemStack result = recipe.map(holder -> holder.value().assemble(recipeInput, level.registryAccess()))
                    .orElse(ItemStack.EMPTY);
            StackState outputState = ItemSummaries.state(output, registries);
            StackState resultState = ItemSummaries.state(result, registries);
            OutputAcceptance acceptance = FurnaceRules.outputAcceptance(outputState, resultState,
                    furnace.getMaxStackSize());
            List<String> differing = ComponentDiff.differingTypes(ItemSummaries.patch(output, registries),
                    ItemSummaries.patch(result, registries));
            int fuelBurnTime = fuel.isEmpty() ? 0 : fuel.getBurnTime(recipeType);
            boolean lit = furnace.litTime > 0;

            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.FURNACE,
                    block.state().getBlock().getName().getString(), Presentation.FACTS);
            aspect.fact(Fact.of("recipe_type", "Recipe type", recipeTypeId));
            Fact.Builder recipeFact = Fact.builder(VanillaFacts.RECIPE_FACT, "Recipe");
            if (input.isEmpty()) {
                recipeFact.value("No input").tone(Tone.MUTED);
            } else if (recipe.isEmpty()) {
                recipeFact.value("None for " + ItemSummaries.name(input)).tone(Tone.NEGATIVE)
                        .evidence(EvidenceKind.DERIVED_RESULT);
            } else {
                String id = recipe.orElseThrow().id().toString();
                recipeFact.value(id).link(Link.to("Recipe", new SubjectRef.Recipe(id)));
            }
            aspect.fact(recipeFact.build());
            aspect.fact(Fact.builder("result", "Result").value(result.isEmpty() ? "None" : ItemSummaries.describe(result))
                    .canonical(ItemSummaries.canonical(result, registries)).build());
            if (recipe.isPresent()) {
                aspect.fact(acceptanceFact(acceptance, outputState, resultState, differing, furnace.getMaxStackSize()));
            }
            aspect.fact(Fact.builder(VanillaFacts.BURN, "Fuel burning")
                    .value(lit ? furnace.litTime + " of " + furnace.litDuration + " ticks left" : "Not lit")
                    .role(FactRole.VOLATILE)
                    .tone(lit ? Tone.NEUTRAL : Tone.MUTED)
                    .build());
            aspect.fact(Fact.builder(VanillaFacts.FUEL_VALUE, "Fuel value")
                    .value(fuel.isEmpty() ? "No fuel"
                            : fuelBurnTime > 0 ? ItemSummaries.name(fuel) + " burns " + fuelBurnTime + " ticks"
                            : ItemSummaries.name(fuel) + " is not a fuel here")
                    .tone(!fuel.isEmpty() && fuelBurnTime == 0 ? Tone.NEGATIVE : Tone.NEUTRAL)
                    .build());
            aspect.fact(Fact.builder(VanillaFacts.PROGRESS, "Progress")
                    .value(furnace.cookingProgress + " / " + furnace.cookingTotalTime + " ticks")
                    .role(FactRole.VOLATILE)
                    .build());

            List<FurnaceDiagnoser.Extractor> extractors = new ArrayList<>();
            for (Neighbors.Connection connection : Neighbors.scan(block, context).connections()) {
                if (connection.kind() == Neighbors.Kind.PULL && connection.pull() != null) {
                    TransferProbes.Pull pull = connection.pull();
                    extractors.add(new FurnaceDiagnoser.Extractor("The " + connection.name().toLowerCase(Locale.ROOT)
                            + " below", connection.link(), pull.checked() && pull.possible(), pull.describe(),
                            connection.factPath()));
                }
            }
            FurnaceDiagnoser.Snapshot snapshot = new FurnaceDiagnoser.Snapshot(
                    level.shouldTickBlocksAt(block.pos()),
                    ItemSummaries.state(input, registries),
                    ItemSummaries.state(fuel, registries),
                    outputState,
                    recipe.isPresent(),
                    recipeTypeName,
                    resultState,
                    acceptance,
                    furnace.getMaxStackSize(),
                    differing,
                    lit,
                    furnace.litTime,
                    fuelBurnTime,
                    furnace.cookingProgress,
                    furnace.cookingTotalTime,
                    extractors
            );
            sink.diagnosis(DIAGNOSIS_PRIORITY, FurnaceDiagnoser.diagnose(snapshot));
        }

        private static Fact acceptanceFact(OutputAcceptance acceptance, StackState output, StackState result,
                                           List<String> differing, int containerMax) {
            String value = switch (acceptance) {
                case EMPTY -> "Empty: the result fits";
                case MERGE -> "The result merges into the output";
                case STACK_LIMIT -> "Full: the stack limit is " + FurnaceRules.effectiveLimit(output, result, containerMax);
                case DIFFERENT_ITEM -> "Holds " + output.name() + "; the result is " + result.name();
                case DIFFERENT_COMPONENTS -> "Differs from the result by " + String.join(", ", differing);
                case NO_RESULT -> "The recipe produces nothing for this input";
            };
            return Fact.builder(VanillaFacts.OUTPUT_ACCEPTANCE, "Output")
                    .value(value)
                    .canonical(acceptance.name())
                    .evidence(EvidenceKind.DERIVED_RESULT)
                    .tone(acceptance.accepts() ? Tone.POSITIVE : Tone.NEGATIVE)
                    .build();
        }
    }

    /** Hoppers: enabled state, cooldown, and what they would push and pull now. */
    static final class Hopper implements AspectProvider<ResolvedSubject.Block> {
        @Override
        public String id() {
            return VanillaFacts.HOPPER;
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
            return block.blockEntity() instanceof HopperBlockEntity && !LootGuard.blocksReads(block.level(), block.pos());
        }

        @Override
        public void contribute(ResolvedSubject.Block block, InspectionContext context, InspectionSink sink) {
            HopperBlockEntity hopper = (HopperBlockEntity) block.blockEntity();
            Level level = block.level();
            BlockState state = block.state();
            boolean enabled = state.getValue(HopperBlock.ENABLED);
            Direction facing = state.getValue(HopperBlock.FACING);
            List<ItemStack> contents = new ArrayList<>(hopper.getContainerSize());
            boolean empty = true;
            boolean full = true;
            for (int slot = 0; slot < hopper.getContainerSize(); slot++) {
                ItemStack stack = hopper.getItem(slot);
                contents.add(stack);
                empty &= stack.isEmpty();
                full &= !stack.isEmpty() && stack.getCount() >= stack.getMaxStackSize();
            }

            Fact.Builder pushFact = Fact.builder(VanillaFacts.PUSH, "Push").evidence(EvidenceKind.DERIVED_RESULT);
            HopperDiagnoser.Transfer push = push(block, facing, contents, context, pushFact);
            Fact.Builder pullFact = Fact.builder(VanillaFacts.PULL, "Pull").evidence(EvidenceKind.DERIVED_RESULT);
            HopperDiagnoser.Transfer pull = pull(block, hopper, full, context, pullFact);

            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.HOPPER, "Hopper", Presentation.FACTS);
            aspect.fact(Fact.builder(VanillaFacts.ENABLED, "Enabled").value(enabled ? "Yes" : "No: powered by redstone")
                    .tone(enabled ? Tone.NEUTRAL : Tone.NEGATIVE).build());
            aspect.fact(Fact.of("facing", "Facing", Locations.sideName(facing)));
            aspect.fact(Fact.builder(VanillaFacts.COOLDOWN, "Cooldown")
                    .value(Math.max(0, hopper.cooldownTime) + " ticks")
                    .role(FactRole.VOLATILE)
                    .build());
            aspect.fact(pushFact.build());
            aspect.fact(pullFact.build());

            HopperDiagnoser.Snapshot snapshot = new HopperDiagnoser.Snapshot(level.shouldTickBlocksAt(block.pos()),
                    enabled, BlockProviders.poweredBy(level, block.pos()), empty, full,
                    Math.max(0, hopper.cooldownTime), push, pull);
            sink.diagnosis(DIAGNOSIS_PRIORITY, HopperDiagnoser.diagnose(snapshot));
        }

        private static HopperDiagnoser.Transfer push(ResolvedSubject.Block block, Direction facing,
                                                      List<ItemStack> contents, InspectionContext context,
                                                      Fact.Builder fact) {
            Level level = block.level();
            BlockPos target = block.pos().relative(facing);
            Direction targetFace = facing.getOpposite();
            if (!level.isLoaded(target)) {
                fact.value("The block " + Locations.relative(facing) + " is in an unloaded chunk").tone(Tone.MUTED);
                return HopperDiagnoser.Transfer.unchecked("the block " + Locations.relative(facing), null,
                        "its chunk is not loaded");
            }
            String name = level.getBlockState(target).getBlock().getName().getString();
            String description = name + " at " + target.getX() + " " + target.getY() + " " + target.getZ()
                    + " (" + Locations.sideName(targetFace) + " face)";
            Link link = Link.to(name + " " + Locations.sideName(targetFace) + " face",
                    Locations.face(level, target, targetFace));
            fact.link(link).link(Link.to(name, Locations.block(level, target)));
            if (LootGuard.pendingLoot(level, target).isPresent()) {
                fact.value("Into " + description + ": not checked because its loot is not generated").tone(Tone.MUTED);
                return HopperDiagnoser.Transfer.unchecked(description, link, "its loot is not generated");
            }
            IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, target, targetFace);
            if (handler == null) {
                int entities = containerEntities(level, target, targetFace);
                fact.value(entities > 0
                        ? "No block inventory " + Locations.relative(facing) + "; " + entities + " container entities"
                        : "No inventory " + Locations.relative(facing)).tone(Tone.MUTED);
                return HopperDiagnoser.Transfer.none(entities);
            }
            List<ItemStack> candidates = TransferProbes.candidates(contents, Neighbors.MAX_CANDIDATES);
            if (candidates.isEmpty()) {
                fact.value("Into " + description + ": the hopper is empty").tone(Tone.MUTED);
                return new HopperDiagnoser.Transfer(true, description, link, true, false, "", InsertOutcome.NO_SLOTS,
                        "", 0);
            }
            TransferProbes.Insert first = null;
            TransferProbes.Insert accepted = null;
            for (int index = 0; index < candidates.size(); index++) {
                TransferProbes.Insert insert = TransferProbes.insert(handler, candidates.get(index), context);
                if (first == null) {
                    first = insert;
                }
                if (accepted == null && insert.accepted()) {
                    accepted = insert;
                }
                fact.child(Fact.builder("item." + index, insert.candidate().name())
                        .value(insert.accepted() ? "accepted into #" + insert.acceptingSlot() : insert.describe())
                        .canonical(insert.candidate().itemId() + ":"
                                + (insert.checked() ? insert.summary().outcome() : "UNCHECKED"))
                        .evidence(EvidenceKind.DERIVED_RESULT)
                        .tone(!insert.checked() ? Tone.MUTED : insert.accepted() ? Tone.POSITIVE : Tone.NEGATIVE)
                        .build());
            }
            if (!first.checked()) {
                fact.value("Into " + description + ": " + TransferProbes.NOT_CHECKED).tone(Tone.MUTED);
                return HopperDiagnoser.Transfer.unchecked(description, link, TransferProbes.NOT_CHECKED);
            }
            TransferProbes.Insert shown = accepted != null ? accepted : first;
            fact.value("Into " + description + ": " + shown.candidate().name() + " "
                            + (accepted != null ? "accepted" : shown.describe()))
                    .canonical("push:" + (accepted != null))
                    .tone(accepted != null ? Tone.POSITIVE : Tone.NEGATIVE);
            return new HopperDiagnoser.Transfer(true, description, link, true, accepted != null,
                    shown.candidate().name(), shown.summary().outcome(), shown.describe(), 0);
        }

        private static HopperDiagnoser.Transfer pull(ResolvedSubject.Block block, HopperBlockEntity hopper,
                                                      boolean full, InspectionContext context, Fact.Builder fact) {
            Level level = block.level();
            BlockPos source = block.pos().above();
            if (!level.isLoaded(source)) {
                fact.value("The block above is in an unloaded chunk").tone(Tone.MUTED);
                return HopperDiagnoser.Transfer.unchecked("the block above", null, "its chunk is not loaded");
            }
            BlockState sourceState = level.getBlockState(source);
            String name = sourceState.getBlock().getName().getString();
            String description = name + " above (down face)";
            Link link = Link.to(name, Locations.block(level, source));
            fact.link(link);
            if (LootGuard.pendingLoot(level, source).isPresent()) {
                fact.value("From " + description + ": not checked because its loot is not generated").tone(Tone.MUTED);
                return HopperDiagnoser.Transfer.unchecked(description, link, "its loot is not generated");
            }
            IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, source, Direction.DOWN);
            if (handler == null) {
                boolean blocked = sourceState.isCollisionShapeFullBlock(level, source)
                        && !sourceState.is(BlockTags.DOES_NOT_BLOCK_HOPPERS);
                List<ItemEntity> items = blocked ? List.of() : HopperBlockEntity.getItemsAtAndAbove(level, hopper);
                if (items.isEmpty()) {
                    fact.value(blocked ? "No inventory above; the block above blocks item pickup"
                            : "No inventory or items above").tone(Tone.MUTED);
                    return HopperDiagnoser.Transfer.none(0);
                }
                String item = ItemSummaries.name(items.getFirst().getItem());
                fact.value(items.size() + " item entities above; " + (full ? "the hopper is full" : "can pick up " + item))
                        .tone(full ? Tone.NEGATIVE : Tone.POSITIVE);
                return new HopperDiagnoser.Transfer(true, "item entities above", null, true, !full, item,
                        full ? InsertOutcome.FULL : InsertOutcome.ACCEPTED, full ? "the hopper is full" : "", 0);
            }
            TransferProbes.Pull pull = TransferProbes.pull(handler, hopper, context);
            fact.value("From " + description + ": " + pull.describe())
                    .canonical("pull:" + (pull.checked() ? pull.possible() : "unchecked"))
                    .tone(!pull.checked() || pull.nothingToExtract() ? Tone.MUTED
                            : pull.possible() ? Tone.POSITIVE : Tone.NEGATIVE);
            if (!pull.checked()) {
                return HopperDiagnoser.Transfer.unchecked(description, link, TransferProbes.NOT_CHECKED);
            }
            return new HopperDiagnoser.Transfer(true, description, link, true, pull.possible(), pull.item().name(),
                    pull.possible() ? InsertOutcome.ACCEPTED : pull.blocked().outcome(),
                    pull.possible() ? "" : pull.describe(), 0);
        }

        private static int containerEntities(Level level, BlockPos target, Direction side) {
            int count = 0;
            for (Entity entity : level.getEntities((Entity) null, new AABB(target), EntitySelector.ENTITY_STILL_ALIVE)) {
                if (entity.getCapability(Capabilities.ItemHandler.ENTITY_AUTOMATION, side) != null) {
                    count++;
                }
            }
            return count;
        }
    }

    /** Dispensers and droppers: facing and powered state; a dropper's target and what it would accept. */
    static final class Dispenser implements AspectProvider<ResolvedSubject.Block> {
        @Override
        public String id() {
            return VanillaFacts.DISPENSER;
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
            return block.blockEntity() instanceof DispenserBlockEntity
                    && !LootGuard.blocksReads(block.level(), block.pos());
        }

        @Override
        public void contribute(ResolvedSubject.Block block, InspectionContext context, InspectionSink sink) {
            DispenserBlockEntity dispenser = (DispenserBlockEntity) block.blockEntity();
            BlockState state = block.state();
            Level level = block.level();
            Direction facing = state.getValue(DispenserBlock.FACING);
            boolean dropper = state.getBlock() instanceof DropperBlock;
            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.DISPENSER,
                    state.getBlock().getName().getString(), Presentation.FACTS);
            aspect.fact(Fact.of("facing", "Facing", Locations.sideName(facing)));
            aspect.fact(Fact.builder("triggered", "Powered").value(state.getValue(DispenserBlock.TRIGGERED) ? "Yes" : "No")
                    .build());
            if (!dropper) {
                return;
            }
            BlockPos target = block.pos().relative(facing);
            Fact.Builder targetFact = Fact.builder("target", "Drops into").evidence(EvidenceKind.DERIVED_RESULT);
            if (!level.isLoaded(target)) {
                aspect.fact(targetFact.value("The block " + Locations.relative(facing) + " is in an unloaded chunk")
                        .tone(Tone.MUTED).build());
                return;
            }
            String name = level.getBlockState(target).getBlock().getName().getString();
            targetFact.link(Link.to(name, Locations.face(level, target, facing.getOpposite())));
            IItemHandler handler = LootGuard.blocksReads(level, target)
                    ? null
                    : level.getCapability(Capabilities.ItemHandler.BLOCK, target, facing.getOpposite());
            if (handler == null) {
                aspect.fact(targetFact.value(name + ": no inventory; items are dropped into the world").tone(Tone.MUTED)
                        .build());
                return;
            }
            List<ItemStack> contents = new ArrayList<>(dispenser.getContainerSize());
            for (int slot = 0; slot < dispenser.getContainerSize(); slot++) {
                contents.add(dispenser.getItem(slot));
            }
            List<ItemStack> candidates = TransferProbes.candidates(contents, Neighbors.MAX_CANDIDATES);
            for (int index = 0; index < candidates.size(); index++) {
                TransferProbes.Insert insert = TransferProbes.insert(handler, candidates.get(index), context);
                targetFact.child(Fact.builder("item." + index, insert.candidate().name())
                        .value(insert.accepted() ? "accepted" : insert.describe())
                        .evidence(EvidenceKind.DERIVED_RESULT)
                        .tone(!insert.checked() ? Tone.MUTED : insert.accepted() ? Tone.POSITIVE : Tone.NEGATIVE)
                        .build());
            }
            aspect.fact(targetFact.value(name + " (" + Locations.sideName(facing.getOpposite()) + " face)").build());
        }
    }
}
