package com.github.minecraft_ta.totaldebug.server.inspection;

/**
 * Who may inspect on this server. Inspection can reveal the contents of any loaded container, so it requires operator
 * permission by default. The single-player owner and LAN host is always allowed, because a world without cheats gives
 * its owner no operator level.
 */
record InspectionPolicy(boolean enabled, boolean operatorOnly) {
    Decision evaluate(boolean singleplayerOwner, boolean operator) {
        if (!this.enabled) {
            return Decision.rejected("Inspection is disabled by the server configuration.");
        }
        if (singleplayerOwner) {
            return Decision.accepted();
        }
        if (this.operatorOnly && !operator) {
            return Decision.rejected("Inspection requires operator permission on this server.");
        }
        return Decision.accepted();
    }

    record Decision(boolean allowed, String rejectionReason) {
        static Decision accepted() {
            return new Decision(true, "");
        }

        static Decision rejected(String reason) {
            return new Decision(false, reason);
        }
    }
}
