package com.github.minecraft_ta.totaldebug.client;

import com.github.minecraft_ta.totaldebug.client.input.InspectionTarget;
import java.util.Objects;
import java.util.Optional;

/** Applies the shared F6 rule: inspect a resolved target, otherwise focus Companion. */
final class InspectOperation {
    private final Actions actions;

    InspectOperation(Actions actions) {
        this.actions = Objects.requireNonNull(actions, "actions");
    }

    void inspectOrFocus(Optional<InspectionTarget> target) {
        Objects.requireNonNull(target, "target");
        if (target.isPresent()) {
            this.actions.inspect(target.get());
            return;
        }

        this.actions.focusCompanion();
    }

    interface Actions {
        void inspect(InspectionTarget target);

        void focusCompanion();
    }
}
