package com.github.minecraft_ta.totaldebug.client.input;

import org.junit.jupiter.api.Test;
import net.minecraft.client.KeyMapping;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodeViewInputTest {
    private static final class TestKeyMapping extends KeyMapping {
        int clicks;
        boolean held;
        TestKeyMapping() { super("inspection-test", 295, "test"); }
        @Override public boolean consumeClick() {
            if (clicks == 0) return false;
            clicks--;
            return true;
        }
        @Override public boolean isDown() { return held; }
    }

    @Test
    void shortPressesSurviveBetweenTicksAndHeldKeysDoNotRepeat() {
        var input = new CodeViewInput(target -> {}, target -> {});
        var binding = new TestKeyMapping();
        binding.clicks++;
        assertTrue(input.consumeWorldPress(binding, true));
        assertFalse(input.consumeWorldPress(binding, true));
        binding.held = true;
        binding.clicks++;
        assertTrue(input.consumeWorldPress(binding, true));
        binding.clicks++;
        assertFalse(input.consumeWorldPress(binding, true));
        binding.held = false;
        assertFalse(input.consumeWorldPress(binding, true));
        binding.clicks++;
        assertFalse(input.consumeWorldPress(binding, false));
        assertFalse(input.consumeWorldPress(binding, true));
    }

    @Test
    void emptyScreenResolverFallsBackToTheContainerSlot() {
        AtomicBoolean containerLookupCalled = new AtomicBoolean();

        CodeViewInput.resolveHoveredItem(
                (screen, mouseX, mouseY) -> Optional.empty(),
                null,
                10,
                20,
                () -> {
                    containerLookupCalled.set(true);
                    return Optional.empty();
                }
        );

        assertTrue(containerLookupCalled.get());
    }

    @Test
    void screenResolverLifecycleRequiresTheSameInstalledInstance() {
        var input = new CodeViewInput(target -> {
        }, target -> { });
        ScreenItemStackResolver installed = (screen, mouseX, mouseY) -> Optional.empty();
        ScreenItemStackResolver other = (screen, mouseX, mouseY) -> Optional.empty();

        input.installScreenItemResolver(installed);

        assertThrows(IllegalStateException.class, () -> input.installScreenItemResolver(other));
        assertThrows(IllegalStateException.class, () -> input.removeScreenItemResolver(other));

        input.removeScreenItemResolver(installed);
    }
}
