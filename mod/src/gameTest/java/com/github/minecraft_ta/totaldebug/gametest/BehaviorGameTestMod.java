package com.github.minecraft_ta.totaldebug.gametest;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

@Mod("total_debug_tests")
public final class BehaviorGameTestMod {
    public BehaviorGameTestMod(IEventBus bus) {
        bus.addListener((RegisterGameTestsEvent event) -> event.register(NativeBehaviorGameTests.class));
    }
}
