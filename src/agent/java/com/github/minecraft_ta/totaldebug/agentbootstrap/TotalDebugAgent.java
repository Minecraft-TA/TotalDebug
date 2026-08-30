package com.github.minecraft_ta.totaldebug.agentbootstrap;

import java.lang.instrument.Instrumentation;

public final class TotalDebugAgent {
    private TotalDebugAgent() {
    }

    public static void premain(String arguments, Instrumentation instrumentation) {
        AgentAccess.install(instrumentation, arguments);
    }

    public static void agentmain(String arguments, Instrumentation instrumentation) {
        AgentAccess.install(instrumentation, arguments);
    }
}
