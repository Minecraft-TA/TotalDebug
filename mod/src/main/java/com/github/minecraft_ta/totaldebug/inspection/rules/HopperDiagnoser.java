package com.github.minecraft_ta.totaldebug.inspection.rules;

import com.github.minecraft_ta.totaldebug.inspection.rules.ProbeRules.InsertOutcome;
import com.github.minecraft_ta.totaldebug.protocol.inspection.CodeRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Diagnosis;
import com.github.minecraft_ta.totaldebug.protocol.inspection.EvidenceKind;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static com.github.minecraft_ta.totaldebug.inspection.rules.VanillaFacts.path;

/** Explains what a hopper is doing, using the NeoForge hopper transfer hooks as its rules. */
public final class HopperDiagnoser {
    private HopperDiagnoser() {
    }

    /**
     * @param poweredBy the strongest powering side and signal, for example {@code west (signal 15)}, or empty
     */
    public record Snapshot(
            boolean ticking,
            boolean enabled,
            String poweredBy,
            boolean empty,
            boolean full,
            int cooldown,
            Transfer push,
            Transfer pull
    ) {
        public Snapshot {
            poweredBy = Objects.requireNonNull(poweredBy, "poweredBy");
            Objects.requireNonNull(push, "push");
            Objects.requireNonNull(pull, "pull");
        }
    }

    /**
     * One direction of movement. {@code targetPresent} is whether a block inventory exists there; {@code checked}
     * whether the simulation ran; {@code possible} whether it moved at least one item; {@code item} the item the
     * outcome refers to. When unchecked, {@code detail} says why.
     *
     * @param containerEntities container entities that would be used when no block inventory exists
     */
    public record Transfer(
            boolean targetPresent,
            String target,
            Link link,
            boolean checked,
            boolean possible,
            String item,
            InsertOutcome outcome,
            String detail,
            int containerEntities
    ) {
        public Transfer {
            target = Objects.requireNonNull(target, "target");
            item = Objects.requireNonNull(item, "item");
            Objects.requireNonNull(outcome, "outcome");
            detail = Objects.requireNonNull(detail, "detail");
            if (possible && !checked) {
                throw new IllegalArgumentException("An unchecked transfer cannot be possible");
            }
        }

        public static Transfer none(int containerEntities) {
            return new Transfer(false, "", null, true, false, "", InsertOutcome.NO_SLOTS, "", containerEntities);
        }

        public static Transfer unchecked(String target, Link link, String reason) {
            return new Transfer(true, target, link, false, false, "", InsertOutcome.NO_SLOTS, reason, 0);
        }
    }

    public static Diagnosis diagnose(Snapshot hopper) {
        List<Statement> statements = new ArrayList<>();
        String pushPath = path(VanillaFacts.HOPPER, VanillaFacts.PUSH);
        String pullPath = path(VanillaFacts.HOPPER, VanillaFacts.PULL);

        if (!hopper.ticking()) {
            statements.add(Statement.of("ticking", "Block entities here are not ticking: the position is outside "
                    + "the simulation distance.", EvidenceKind.CURRENT_FACT, path(VanillaFacts.BLOCK, VanillaFacts.TICKING)));
            return new Diagnosis(Diagnosis.State.BLOCKED, "Not ticking", statements);
        }

        if (!hopper.enabled()) {
            statements.add(Statement.of("enabled", "The hopper's enabled state is off.", EvidenceKind.CURRENT_FACT,
                    path(VanillaFacts.HOPPER, VanillaFacts.ENABLED)).withRule("Vanilla hopper tick",
                    VanillaFacts.HOPPER_TICK_RULE));
            if (!hopper.poweredBy().isEmpty()) {
                statements.add(Statement.of("powered", "Powered from " + hopper.poweredBy() + ".",
                        EvidenceKind.CURRENT_FACT, path(VanillaFacts.BLOCK, VanillaFacts.REDSTONE)));
            }
            return new Diagnosis(Diagnosis.State.BLOCKED, "Disabled by redstone", statements);
        }

        Transfer push = hopper.push();
        Transfer pull = hopper.pull();
        if (push.possible() || pull.possible()) {
            if (push.possible()) {
                statements.add(transfer("push", "Can push " + push.item() + " into " + push.target() + ".",
                        pushPath, push, VanillaFacts.HOPPER_PUSH_RULE));
            }
            if (pull.possible()) {
                statements.add(transfer("pull", "Can pull " + pull.item() + " from " + pull.target() + ".",
                        pullPath, pull, VanillaFacts.HOPPER_PULL_RULE));
            }
            if (hopper.cooldown() > 0) {
                statements.add(Statement.of("cooldown", "The next transfer waits " + hopper.cooldown()
                        + " ticks of cooldown.", EvidenceKind.CURRENT_FACT, path(VanillaFacts.HOPPER, VanillaFacts.COOLDOWN)));
            }
            return new Diagnosis(Diagnosis.State.WORKING, "Can move items now", statements);
        }

        if (!hopper.empty()) {
            if (!push.targetPresent()) {
                String text = push.containerEntities() > 0
                        ? "No block inventory is in front; " + push.containerEntities()
                                + " container entities there could receive items."
                        : "No inventory is in front of the hopper.";
                statements.add(Statement.of("push", text, EvidenceKind.CURRENT_FACT, pushPath));
                addPull(statements, pull, pullPath);
                return new Diagnosis(Diagnosis.State.WAITING, "Holding items: nothing to push into", statements);
            }
            if (!push.checked()) {
                statements.add(Statement.of("push", "Pushing into " + push.target() + " was not checked: "
                        + push.detail() + ".", EvidenceKind.CURRENT_FACT, pushPath));
                addPull(statements, pull, pullPath);
                return new Diagnosis(Diagnosis.State.UNKNOWN, "Holding items", statements);
            }
            String headline = push.outcome() == InsertOutcome.FULL
                    ? "Waiting: target full"
                    : "Blocked: target rejects " + push.item();
            statements.add(Statement.of("target", "Pushes into " + push.target() + ".", EvidenceKind.CURRENT_FACT,
                    pushPath));
            statements.add(transfer("push", "Inserting " + push.item() + " was rejected: " + push.detail() + ".",
                    pushPath, push, VanillaFacts.HOPPER_PUSH_RULE));
            addPull(statements, pull, pullPath);
            return new Diagnosis(push.outcome() == InsertOutcome.FULL ? Diagnosis.State.WAITING : Diagnosis.State.BLOCKED,
                    headline, statements);
        }

        statements.add(Statement.of("empty", "The hopper is empty.", EvidenceKind.CURRENT_FACT,
                path(VanillaFacts.INVENTORY)));
        addPull(statements, pull, pullPath);
        return new Diagnosis(Diagnosis.State.IDLE, "Idle: nothing to move", statements);
    }

    private static void addPull(List<Statement> statements, Transfer pull, String pullPath) {
        if (!pull.targetPresent()) {
            statements.add(Statement.of("pull", pull.detail().isEmpty() ? "No inventory above to pull from."
                    : pull.detail() + ".", EvidenceKind.CURRENT_FACT, pullPath));
        } else if (!pull.checked()) {
            statements.add(Statement.of("pull", "Pulling from " + pull.target() + " was not checked: "
                    + pull.detail() + ".", EvidenceKind.CURRENT_FACT, pullPath));
        } else if (!pull.detail().isEmpty()) {
            statements.add(transfer("pull", "Nothing can be pulled from " + pull.target() + ": " + pull.detail() + ".",
                    pullPath, pull, VanillaFacts.HOPPER_PULL_RULE));
        }
    }

    private static Statement transfer(String key, String text, String factPath, Transfer transfer, CodeRef rule) {
        Statement statement = Statement.of(key, text, EvidenceKind.DERIVED_RESULT, factPath)
                .withRule(VanillaFacts.SIMULATED, rule);
        return transfer.link() == null ? statement : statement.withLinks(List.of(transfer.link()));
    }
}
