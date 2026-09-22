package com.github.minecraft_ta.totaldebug.inspection.vanilla;

import com.github.minecraft_ta.totaldebug.inspection.AspectProvider;
import com.github.minecraft_ta.totaldebug.inspection.InspectionContext;
import com.github.minecraft_ta.totaldebug.inspection.InspectionLimits;
import com.github.minecraft_ta.totaldebug.inspection.InspectionSink;
import com.github.minecraft_ta.totaldebug.inspection.ItemSummaries;
import com.github.minecraft_ta.totaldebug.inspection.Locations;
import com.github.minecraft_ta.totaldebug.inspection.ResolvedSubject;
import com.github.minecraft_ta.totaldebug.inspection.rules.VanillaFacts;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.FactRole;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Presentation;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import java.util.List;
import java.util.StringJoiner;

/** Providers for recipes and entities. */
final class DefinitionProviders {
    private static final int MAX_ALTERNATIVES = 8;

    private DefinitionProviders() {
    }

    /** A recipe's effective definition: type, ingredients and result. */
    static final class RecipeFacts implements AspectProvider<ResolvedSubject.Recipe> {
        @Override
        public String id() {
            return VanillaFacts.RECIPE;
        }

        @Override
        public Class<ResolvedSubject.Recipe> subjectType() {
            return ResolvedSubject.Recipe.class;
        }

        @Override
        public boolean applies(ResolvedSubject.Recipe subject, InspectionContext context) {
            return true;
        }

        @Override
        public void contribute(ResolvedSubject.Recipe subject, InspectionContext context, InspectionSink sink) {
            Recipe<?> recipe = subject.holder().value();
            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.RECIPE, "Recipe", Presentation.FACTS);
            aspect.fact(Fact.of("type", "Type", String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()))));
            aspect.fact(Fact.of("serializer", "Serializer",
                    String.valueOf(BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer()))));
            NonNullList<Ingredient> ingredients = recipe.getIngredients();
            Fact.Builder ingredientFact = Fact.builder("ingredients", "Ingredients")
                    .value(ingredients.size() + (ingredients.size() == 1 ? " ingredient" : " ingredients"));
            for (int index = 0; index < ingredients.size() && index < InspectionLimits.MAX_CHILDREN_PER_FACT; index++) {
                ingredientFact.child(Fact.of("ingredient." + index, "#" + index, describe(ingredients.get(index))));
            }
            aspect.fact(ingredientFact.build());
            ItemStack result = recipe.getResultItem(context.registries());
            Fact.Builder resultFact = Fact.builder("result", "Result").value(ItemSummaries.describe(result))
                    .canonical(ItemSummaries.canonical(result, context.registries()));
            if (!result.isEmpty()) {
                resultFact.link(Link.to("Item type", new SubjectRef.ItemType(ItemSummaries.itemId(result.getItem()))));
            }
            aspect.fact(resultFact.build());
            if (recipe instanceof AbstractCookingRecipe cooking) {
                aspect.fact(Fact.of("cooking_time", "Cooking time", cooking.getCookingTime() + " ticks"));
                aspect.fact(Fact.of("experience", "Experience", Float.toString(cooking.getExperience())));
            }
            if (!recipe.getGroup().isEmpty()) {
                aspect.fact(Fact.of("group", "Group", recipe.getGroup()));
            }
        }

        private static String describe(Ingredient ingredient) {
            if (ingredient.isEmpty()) {
                return "Empty";
            }
            ItemStack[] items = ingredient.getItems();
            if (items.length == 1) {
                return ItemSummaries.name(items[0]);
            }
            StringJoiner joiner = new StringJoiner(", ", "Any of: ", items.length > MAX_ALTERNATIVES ? ", …" : "");
            for (int index = 0; index < items.length && index < MAX_ALTERNATIVES; index++) {
                joiner.add(ItemSummaries.name(items[index]));
            }
            return joiner.toString();
        }
    }

    /** Identity and basic state of a loaded entity. */
    static final class EntityFacts implements AspectProvider<ResolvedSubject.EntitySubject> {
        @Override
        public String id() {
            return VanillaFacts.ENTITY;
        }

        @Override
        public Class<ResolvedSubject.EntitySubject> subjectType() {
            return ResolvedSubject.EntitySubject.class;
        }

        @Override
        public boolean applies(ResolvedSubject.EntitySubject subject, InspectionContext context) {
            return true;
        }

        @Override
        public void contribute(ResolvedSubject.EntitySubject subject, InspectionContext context, InspectionSink sink) {
            Entity entity = subject.entity();
            InspectionSink.AspectBuilder aspect = sink.aspect(VanillaFacts.ENTITY, "Entity", Presentation.FACTS);
            aspect.fact(Fact.of("type", "Type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString()));
            aspect.fact(Fact.builder("position", "Position")
                    .value(Locations.describe(entity.level(), entity.blockPosition()))
                    .role(FactRole.IDENTITY)
                    .build());
            aspect.fact(Fact.of("alive", "Alive", entity.isAlive() ? "Yes" : "No"));
            if (entity instanceof LivingEntity living) {
                aspect.fact(Fact.builder("health", "Health").value(living.getHealth() + " / " + living.getMaxHealth())
                        .role(FactRole.VOLATILE).build());
            }
            Entity vehicle = entity.getVehicle();
            if (vehicle != null) {
                aspect.fact(Fact.builder("vehicle", "Riding").value(vehicle.getName().getString())
                        .link(Link.to(vehicle.getName().getString(), new SubjectRef.Entity(vehicle.getUUID()))).build());
            }
            List<Entity> passengers = entity.getPassengers();
            if (!passengers.isEmpty()) {
                Fact.Builder fact = Fact.builder("passengers", "Passengers").value(Integer.toString(passengers.size()));
                for (int index = 0; index < passengers.size() && index < InspectionLimits.MAX_CHILDREN_PER_FACT; index++) {
                    Entity passenger = passengers.get(index);
                    fact.child(Fact.builder("passenger." + index, passenger.getName().getString())
                            .value(BuiltInRegistries.ENTITY_TYPE.getKey(passenger.getType()).toString())
                            .link(Link.to("Entity", new SubjectRef.Entity(passenger.getUUID())))
                            .build());
                }
                aspect.fact(fact.build());
            }
        }
    }
}
