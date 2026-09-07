package com.github.minecraft_ta.totaldebug.behavior;

/** Shared base for world-owned behavior. Persistent object data belongs in the supplied state tag. */
public abstract sealed class DebugBehavior permits DebugItemBehavior, DebugBlockBehavior {
}
