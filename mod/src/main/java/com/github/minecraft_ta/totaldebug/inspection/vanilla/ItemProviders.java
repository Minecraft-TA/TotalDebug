package com.github.minecraft_ta.totaldebug.inspection.vanilla;

import com.github.minecraft_ta.totaldebug.inspection.AspectProvider;
import com.github.minecraft_ta.totaldebug.inspection.InspectionContext;
import com.github.minecraft_ta.totaldebug.inspection.InspectionLimits;
import com.github.minecraft_ta.totaldebug.inspection.InspectionSink;
import com.github.minecraft_ta.totaldebug.inspection.ItemSummaries;
import com.github.minecraft_ta.totaldebug.inspection.ResolvedSubject;
import com.github.minecraft_ta.totaldebug.inspection.rules.ComponentDiff;
import com.github.minecraft_ta.totaldebug.inspection.rules.VanillaFacts;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.FactRole;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Presentation;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Tone;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.items.IItemHandler;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Providers for item stacks and item types. */
final class ItemProviders {
    private static final int MAX_LISTED = InspectionLimits.MAX_CHILDREN_PER_FACT;

    private ItemProviders() {
    }

    /** Count, durability, rarity and location of a particular stack. */
    static final class Stack implements AspectProvider<ResolvedSubject.Stack> {
        @Override
        public String id() {
            return VanillaFacts.STACK;
        }

        @Override
        public Class<ResolvedSubject.Stack> subjectType() {
            return ResolvedSubject.Stack.class;
        }

        @Override
        public boolean applies(ResolvedSubject.Stack subject, InspectionContext context) {
            return true;
        }

        @Override
        public void contribute(ResolvedSubject.Stack subject, InspectionContext context, InspectionSink sink) {
            ItemStack stack = subject.stack();
            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.STACK, "Stack", Presentation.FACTS);
            if (subject.owner() != null) {
                aspect.link(subject.owner());
            }
            aspect.fact(Fact.builder("location", "Location").value(subject.location()).role(FactRole.IDENTITY).build());
            if (stack.isEmpty()) {
                aspect.fact(Fact.builder("item", "Item").value("Empty").tone(Tone.MUTED).build());
                return;
            }
            String itemId = ItemSummaries.itemId(stack.getItem());
            aspect.fact(Fact.builder("item", "Item").value(itemId)
                    .link(Link.to("Item type", new SubjectRef.ItemType(itemId))).build());
            aspect.fact(Fact.builder("count", "Count").value(stack.getCount() + " / " + stack.getMaxStackSize())
                    .tag(stack.getCount() >= stack.getMaxStackSize() ? "full" : "").build());
            if (stack.isDamageableItem()) {
                int remaining = stack.getMaxDamage() - stack.getDamageValue();
                aspect.fact(Fact.of("durability", "Durability", remaining + " of " + stack.getMaxDamage() + " left"));
            }
            aspect.fact(Fact.of("rarity", "Rarity", stack.getRarity().name().toLowerCase(Locale.ROOT)));
        }
    }

    /** What differs from a normal stack of this item: the stack's component patch. */
    static final class Components implements AspectProvider<ResolvedSubject.Stack> {
        @Override
        public String id() {
            return VanillaFacts.COMPONENTS;
        }

        @Override
        public Class<ResolvedSubject.Stack> subjectType() {
            return ResolvedSubject.Stack.class;
        }

        @Override
        public boolean applies(ResolvedSubject.Stack subject, InspectionContext context) {
            return !subject.stack().isEmpty();
        }

        @Override
        public void contribute(ResolvedSubject.Stack subject, InspectionContext context, InspectionSink sink) {
            ItemStack stack = subject.stack();
            HolderLookup.Provider registries = context.registries();
            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.COMPONENTS, "Differences from the item's defaults",
                    Presentation.COMPONENTS);
            List<ComponentDiff.Row> rows = ComponentDiff.diff(ItemSummaries.defaults(stack.getItem(), registries),
                    ItemSummaries.patch(stack, registries));
            if (rows.isEmpty()) {
                aspect.fact(Fact.builder("none", "Components")
                        .value("No differences from " + ItemSummaries.itemId(stack.getItem()) + " defaults")
                        .tone(Tone.MUTED)
                        .build());
                return;
            }
            for (ComponentDiff.Row row : rows) {
                Fact.Builder fact = Fact.builder(componentKey(row.type()), row.type())
                        .tag(row.change().name().toLowerCase(Locale.ROOT))
                        .value(row.change() == ComponentDiff.Change.REMOVED ? "Removed" : row.value());
                if (row.change() != ComponentDiff.Change.ADDED && !row.defaultValue().isEmpty()) {
                    fact.child(Fact.builder("default", "Default").value(row.defaultValue()).tone(Tone.MUTED).build());
                }
                aspect.fact(fact.build());
            }
        }
    }

    /** Fact keys cannot contain {@code /}; component ids may. */
    static String componentKey(String type) {
        return type.replace('/', '+');
    }

    /** Items, fluids and energy stored inside a stack through its item capabilities. */
    static final class StoredContents implements AspectProvider<ResolvedSubject.Stack> {
        @Override
        public String id() {
            return VanillaFacts.ITEM_CONTENTS;
        }

        @Override
        public Class<ResolvedSubject.Stack> subjectType() {
            return ResolvedSubject.Stack.class;
        }

        @Override
        public boolean applies(ResolvedSubject.Stack subject, InspectionContext context) {
            ItemStack stack = subject.stack();
            return !stack.isEmpty() && (stack.getCapability(Capabilities.ItemHandler.ITEM) != null
                    || stack.getCapability(Capabilities.FluidHandler.ITEM) != null
                    || stack.getCapability(Capabilities.EnergyStorage.ITEM) != null);
        }

        @Override
        public void contribute(ResolvedSubject.Stack subject, InspectionContext context, InspectionSink sink) {
            ItemStack stack = subject.stack().copy();
            IItemHandler items = stack.getCapability(Capabilities.ItemHandler.ITEM);
            if (items != null) {
                InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.ITEM_CONTENTS, "Stored items",
                        Presentation.SLOTS);
                int slots = items.getSlots();
                for (int slot = 0; slot < slots && slot < InspectionLimits.MAX_SLOTS; slot++) {
                    aspect.fact(BlockProviders.slotFact(VanillaFacts.slotKey(slot), "#" + slot,
                            items.getStackInSlot(slot), null, context));
                }
                aspect.omitted(Math.max(0, slots - InspectionLimits.MAX_SLOTS));
            }
            IFluidHandlerItem fluids = stack.getCapability(Capabilities.FluidHandler.ITEM);
            if (fluids != null) {
                InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.ITEM_FLUIDS, "Stored fluids",
                        Presentation.FACTS);
                for (int tank = 0; tank < fluids.getTanks() && tank < MAX_LISTED; tank++) {
                    FluidStack fluid = fluids.getFluidInTank(tank);
                    aspect.fact(Fact.builder("tank." + tank, "Tank " + tank)
                            .value((fluid.isEmpty() ? "Empty" : fluid.getHoverName().getString() + " " + fluid.getAmount())
                                    + " / " + fluids.getTankCapacity(tank) + " mB")
                            .tone(fluid.isEmpty() ? Tone.MUTED : Tone.NEUTRAL)
                            .build());
                }
            }
            IEnergyStorage energy = stack.getCapability(Capabilities.EnergyStorage.ITEM);
            if (energy != null) {
                sink.aspect(VanillaFacts.ITEM_ENERGY, "Stored energy", Presentation.FACTS)
                        .fact(Fact.of("stored", "Stored", energy.getEnergyStored() + " / " + energy.getMaxEnergyStored()
                                + " FE"))
                        .fact(Fact.of("receive", "Receives", energy.canReceive() ? "Yes" : "No"))
                        .fact(Fact.of("extract", "Extracts", energy.canExtract() ? "Yes" : "No"));
            }
        }
    }

    /** What every stack of an item type shares: stack size, default components and tags. */
    static final class ItemType implements AspectProvider<ResolvedSubject.ItemType> {
        @Override
        public String id() {
            return VanillaFacts.ITEM_TYPE;
        }

        @Override
        public Class<ResolvedSubject.ItemType> subjectType() {
            return ResolvedSubject.ItemType.class;
        }

        @Override
        public boolean applies(ResolvedSubject.ItemType subject, InspectionContext context) {
            return true;
        }

        @Override
        public void contribute(ResolvedSubject.ItemType subject, InspectionContext context, InspectionSink sink) {
            Item item = subject.item();
            ItemStack stack = item.getDefaultInstance();
            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.ITEM_TYPE, "Item type", Presentation.FACTS);
            aspect.fact(Fact.of("id", "Id", ItemSummaries.itemId(item)));
            aspect.fact(Fact.of("max_stack", "Stack size", Integer.toString(stack.getMaxStackSize())));
            Fact.Builder defaults = Fact.builder("defaults", "Default components");
            Map<String, String> components = ItemSummaries.defaults(item, context.registries());
            int listed = 0;
            for (Map.Entry<String, String> entry : components.entrySet()) {
                if (listed++ >= MAX_LISTED) {
                    break;
                }
                defaults.child(Fact.of(componentKey(entry.getKey()), entry.getKey(), entry.getValue()));
            }
            aspect.fact(defaults.value(components.size() + " components")
                    .omittedChildren(Math.max(0, components.size() - MAX_LISTED)).build());
            List<String> tags = BuiltInRegistries.ITEM.wrapAsHolder(item).tags()
                    .map(TagKey::location).map(Object::toString).sorted().toList();
            Fact.Builder tagFact = Fact.builder("tags", "Tags").value(tags.isEmpty() ? "None" : tags.size() + " tags");
            for (int index = 0; index < tags.size() && index < MAX_LISTED; index++) {
                tagFact.child(Fact.of("tag." + index, "#" + tags.get(index), tags.get(index)));
            }
            aspect.fact(tagFact.omittedChildren(Math.max(0, tags.size() - MAX_LISTED)).build());
        }
    }
}
