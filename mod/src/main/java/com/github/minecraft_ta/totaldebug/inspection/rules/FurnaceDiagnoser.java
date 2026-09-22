package com.github.minecraft_ta.totaldebug.inspection.rules;

import com.github.minecraft_ta.totaldebug.inspection.rules.FurnaceRules.OutputAcceptance;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Diagnosis;
import com.github.minecraft_ta.totaldebug.protocol.inspection.EvidenceKind;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static com.github.minecraft_ta.totaldebug.inspection.rules.VanillaFacts.path;

/** Explains what a furnace-family block entity is doing, using only the vanilla furnace rules. */
public final class FurnaceDiagnoser {
    static final int INPUT_SLOT = 0;
    static final int FUEL_SLOT = 1;
    static final int OUTPUT_SLOT = 2;

    private FurnaceDiagnoser() {
    }

    /**
     * @param recipeType the recipe type's display name, such as {@code smelting}
     * @param extractors known actors that pull from the output face
     */
    public record Snapshot(
            boolean ticking,
            StackState input,
            StackState fuel,
            StackState output,
            boolean recipeFound,
            String recipeType,
            StackState result,
            OutputAcceptance acceptance,
            int containerMaxStackSize,
            List<String> differingComponents,
            boolean lit,
            int litTime,
            int fuelBurnTime,
            int progress,
            int totalTime,
            List<Extractor> extractors
    ) {
        public Snapshot {
            Objects.requireNonNull(input, "input");
            Objects.requireNonNull(fuel, "fuel");
            Objects.requireNonNull(output, "output");
            recipeType = Objects.requireNonNull(recipeType, "recipeType");
            Objects.requireNonNull(result, "result");
            Objects.requireNonNull(acceptance, "acceptance");
            differingComponents = List.copyOf(differingComponents);
            extractors = List.copyOf(extractors);
        }
    }

    /**
     * An actor that takes items from the output face.
     *
     * @param canTake whether the simulated extraction would succeed now
     * @param detail why, for example {@code all 5 slots: slot full}
     */
    public record Extractor(String description, Link link, boolean canTake, String detail, String factPath) {
        public Extractor {
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(detail, "detail");
            Objects.requireNonNull(factPath, "factPath");
        }
    }

    public static Diagnosis diagnose(Snapshot furnace) {
        String outputPath = path(VanillaFacts.INVENTORY, VanillaFacts.slotKey(OUTPUT_SLOT));
        String inputPath = path(VanillaFacts.INVENTORY, VanillaFacts.slotKey(INPUT_SLOT));
        String fuelPath = path(VanillaFacts.INVENTORY, VanillaFacts.slotKey(FUEL_SLOT));
        String progressPath = path(VanillaFacts.FURNACE, VanillaFacts.PROGRESS);
        String burnPath = path(VanillaFacts.FURNACE, VanillaFacts.BURN);
        List<Statement> statements = new ArrayList<>();

        if (!furnace.ticking()) {
            statements.add(Statement.of("ticking", "Block entities here are not ticking: the position is outside "
                    + "the simulation distance.", EvidenceKind.CURRENT_FACT, path(VanillaFacts.BLOCK, VanillaFacts.TICKING)));
            return new Diagnosis(Diagnosis.State.BLOCKED, "Not ticking", statements);
        }

        if (furnace.input().empty()) {
            statements.add(Statement.of("input", "The input slot is empty.", EvidenceKind.CURRENT_FACT, inputPath));
            if (furnace.lit()) {
                statements.add(Statement.of("burning", "Fuel is still burning for " + furnace.litTime() + " ticks.",
                        EvidenceKind.CURRENT_FACT, burnPath));
            }
            return new Diagnosis(Diagnosis.State.IDLE, "Idle: no input", statements);
        }

        if (!furnace.recipeFound()) {
            statements.add(Statement.of("input", "Input: " + furnace.input().describe() + ".",
                    EvidenceKind.CURRENT_FACT, inputPath));
            statements.add(Statement.of("recipe", "No " + furnace.recipeType() + " recipe accepts "
                            + furnace.input().name() + " in the current recipe manager.",
                    EvidenceKind.DERIVED_RESULT, path(VanillaFacts.FURNACE, VanillaFacts.RECIPE_FACT)));
            return new Diagnosis(Diagnosis.State.BLOCKED, "No recipe for " + furnace.input().name(), statements);
        }

        if (!furnace.acceptance().accepts()) {
            return outputBlocked(furnace, statements, outputPath, progressPath);
        }

        boolean fuelBurns = furnace.fuelBurnTime() > 0;
        if (!furnace.lit() && !fuelBurns) {
            if (furnace.fuel().empty()) {
                statements.add(Statement.of("fuel", "The fuel slot is empty.", EvidenceKind.CURRENT_FACT, fuelPath));
            } else {
                statements.add(Statement.of("fuel", furnace.fuel().name() + " has no burn time in this furnace.",
                        EvidenceKind.DERIVED_RESULT, fuelPath, path(VanillaFacts.FURNACE, VanillaFacts.FUEL_VALUE)));
            }
            statements.add(Statement.of("ready", "The input has a recipe and the output has room.",
                    EvidenceKind.DERIVED_RESULT, path(VanillaFacts.FURNACE, VanillaFacts.RECIPE_FACT),
                    path(VanillaFacts.FURNACE, VanillaFacts.OUTPUT_ACCEPTANCE)));
            return new Diagnosis(Diagnosis.State.WAITING, "Waiting for fuel", statements);
        }

        if (!furnace.lit()) {
            statements.add(Statement.of("ignite", furnace.fuel().name() + " ignites on the next tick.",
                    EvidenceKind.DERIVED_RESULT, fuelPath));
            return new Diagnosis(Diagnosis.State.WORKING, "Starting", statements);
        }

        int percent = furnace.totalTime() <= 0 ? 0 : (int) Math.floor(100.0 * furnace.progress() / furnace.totalTime());
        statements.add(Statement.of("progress", "Progress " + furnace.progress() + " of " + furnace.totalTime()
                + " ticks.", EvidenceKind.CURRENT_FACT, progressPath));
        statements.add(Statement.of("burning", "Fuel burns for " + furnace.litTime() + " more ticks.",
                EvidenceKind.CURRENT_FACT, burnPath));
        return new Diagnosis(Diagnosis.State.WORKING, "Processing: " + percent + "%", statements);
    }

    private static Diagnosis outputBlocked(
            Snapshot furnace,
            List<Statement> statements,
            String outputPath,
            String progressPath
    ) {
        StackState output = furnace.output();
        StackState result = furnace.result();
        String acceptancePath = path(VanillaFacts.FURNACE, VanillaFacts.OUTPUT_ACCEPTANCE);
        if (furnace.acceptance() == OutputAcceptance.NO_RESULT) {
            statements.add(Statement.of("result", "The recipe produces nothing for " + furnace.input().name() + ".",
                    EvidenceKind.DERIVED_RESULT, path(VanillaFacts.FURNACE, VanillaFacts.RECIPE_FACT)));
            return new Diagnosis(Diagnosis.State.BLOCKED, "Recipe has no result", statements);
        }

        int limit = FurnaceRules.effectiveLimit(output, result, furnace.containerMaxStackSize());
        statements.add(Statement.of("output", "The output holds " + output.count() + " of " + limit + " "
                + output.name() + ".", EvidenceKind.CURRENT_FACT, outputPath));
        String mergeText = switch (furnace.acceptance()) {
            case STACK_LIMIT -> "The result " + result.describe() + " cannot merge: the stack limit is " + limit + ".";
            case DIFFERENT_ITEM -> "The result " + result.name() + " cannot merge into " + output.name() + ".";
            case DIFFERENT_COMPONENTS -> "The result cannot merge: the output differs by "
                    + String.join(", ", furnace.differingComponents()) + ".";
            default -> throw new IllegalStateException("Unexpected blocked acceptance " + furnace.acceptance());
        };
        statements.add(Statement.of("merge", mergeText, EvidenceKind.DERIVED_RESULT, outputPath, acceptancePath)
                .withRule("Vanilla furnace output merge", VanillaFacts.FURNACE_MERGE_RULE));
        if (furnace.acceptance() == OutputAcceptance.DIFFERENT_COMPONENTS) {
            statements.add(Statement.of("origin", "This recipe does not produce those components; a command, "
                    + "another mod or an earlier recipe may have placed the output.",
                    EvidenceKind.POSSIBLE_EXPLANATION, outputPath));
        }
        statements.add(Statement.of("progress", "Progress stays at " + furnace.progress() + " while the output is "
                + "blocked.", EvidenceKind.CURRENT_FACT, progressPath));
        if (furnace.extractors().isEmpty()) {
            statements.add(Statement.of("extractors", "No vanilla hopper pulls from the bottom face.",
                    EvidenceKind.DERIVED_RESULT, path(VanillaFacts.CONNECTIONS)));
        }
        for (int index = 0; index < furnace.extractors().size(); index++) {
            Extractor extractor = furnace.extractors().get(index);
            String text = extractor.canTake()
                    ? extractor.description() + " can take " + output.name() + " now."
                    : extractor.description() + " cannot accept " + output.name() + ": " + extractor.detail() + ".";
            Statement statement = Statement.of("extractor." + index, text, EvidenceKind.DERIVED_RESULT,
                    extractor.factPath()).withRule(VanillaFacts.SIMULATED, VanillaFacts.HOPPER_PULL_RULE);
            if (extractor.link() != null) {
                statement = statement.withLinks(List.of(extractor.link()));
            }
            statements.add(statement);
        }
        return new Diagnosis(Diagnosis.State.BLOCKED, "Waiting for output space", statements);
    }
}
