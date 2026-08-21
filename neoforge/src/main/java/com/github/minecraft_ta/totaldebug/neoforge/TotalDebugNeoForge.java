package com.github.minecraft_ta.totaldebug.neoforge;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import net.neoforged.fml.common.Mod;

@Mod(TotalDebug.MOD_ID)
public final class TotalDebugNeoForge {
    public TotalDebugNeoForge() {
        // Run our common setup.
        TotalDebug.init();
    }
}
