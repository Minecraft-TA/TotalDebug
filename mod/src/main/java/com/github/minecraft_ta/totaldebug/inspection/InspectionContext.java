package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.Capture;
import net.minecraft.core.HolderLookup;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Per-inspection state shared by providers: which side is being read, the time and probe budgets, and the
 * registries used to encode values.
 */
public final class InspectionContext {
    private final Capture.Side side;
    private final Capture.Authority authority;
    private final HolderLookup.Provider registries;
    private final boolean probeTransfers;
    private final LongSupplier clock;
    private final long deadline;
    private final Map<String, Object> memo = new HashMap<>();
    private int probes;
    private boolean probesExhausted;

    public InspectionContext(
            Capture.Side side,
            Capture.Authority authority,
            HolderLookup.Provider registries,
            boolean probeTransfers,
            LongSupplier clock,
            long budgetNanos
    ) {
        this.side = Objects.requireNonNull(side, "side");
        this.authority = Objects.requireNonNull(authority, "authority");
        this.registries = registries;
        this.probeTransfers = probeTransfers;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.deadline = clock.getAsLong() + budgetNanos;
    }

    public Capture.Side side() {
        return this.side;
    }

    public Capture.Authority authority() {
        return this.authority;
    }

    public boolean authoritative() {
        return this.authority == Capture.Authority.AUTHORITATIVE;
    }

    /** The registries of the inspected world; absent only in tests that build no values. */
    public HolderLookup.Provider registries() {
        return Objects.requireNonNull(this.registries, "This inspection has no registry access");
    }

    public boolean probeTransfersEnabled() {
        return this.probeTransfers;
    }

    /**
     * Claims one simulated transfer call. Returns false when simulations are disabled or the per-inspection probe
     * budget is spent; callers then report the check as not performed.
     */
    public boolean claimProbe() {
        if (!this.probeTransfers) {
            return false;
        }
        if (this.probes >= InspectionLimits.MAX_PROBES) {
            this.probesExhausted = true;
            return false;
        }
        this.probes++;
        return true;
    }

    public boolean probesExhausted() {
        return this.probesExhausted;
    }

    /** Computes a value once per inspection so providers can share work such as a neighbor scan. */
    @SuppressWarnings("unchecked")
    public <T> T memo(String key, Supplier<T> supplier) {
        if (this.memo.containsKey(key)) {
            return (T) this.memo.get(key);
        }
        T value = supplier.get();
        this.memo.put(key, value);
        return value;
    }

    public boolean timeExhausted() {
        return this.clock.getAsLong() - this.deadline > 0;
    }

    long now() {
        return this.clock.getAsLong();
    }
}
