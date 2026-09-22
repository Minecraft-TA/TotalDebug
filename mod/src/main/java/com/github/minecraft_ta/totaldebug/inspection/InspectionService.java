package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.inspection.vanilla.VanillaProviders;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionValue;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Capture;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Identity;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Notice;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.script.ExecutionValueCapture;
import net.minecraft.world.level.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Builds inspections on the thread that owns the world. The same service serves the logical server and the client's
 * fallback copy; {@link Options} states which one is being read.
 */
public final class InspectionService {
    private final InspectionBuilder builder;

    public InspectionService(List<AspectProvider<?>> providers) {
        this.builder = new InspectionBuilder(providers);
    }

    public static InspectionService vanilla() {
        return new InspectionService(VanillaProviders.all());
    }

    public record Options(Capture.Side side, Capture.Authority authority, boolean includeRaw, boolean probeTransfers) {
        public Options {
            Objects.requireNonNull(side, "side");
            Objects.requireNonNull(authority, "authority");
        }
    }

    public InspectionResult inspect(SubjectRef reference, WorldAccess access, Options options) {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(access, "access");
        Objects.requireNonNull(options, "options");
        long started = System.nanoTime();
        try {
            SubjectResolver.Resolution resolution = SubjectResolver.resolve(reference, access);
            if (resolution instanceof SubjectResolver.Unavailable unavailable) {
                return unavailable.result();
            }
            ResolvedSubject subject = ((SubjectResolver.Resolved) resolution).subject();
            InspectionContext context = new InspectionContext(options.side(), options.authority(),
                    access.registries(), options.probeTransfers(), System::nanoTime, InspectionLimits.TIME_BUDGET_NANOS);
            Identity identity = Identities.of(subject, access.constructEntities());
            InspectionBuilder.Result built = this.builder.build(subject, context);
            List<Notice> notices = new ArrayList<>(built.notices());
            ExecutionValue raw = null;
            if (options.includeRaw()) {
                try {
                    raw = InspectionCodec.trimRaw(ExecutionValueCapture.capture(rawObject(subject)),
                            InspectionCodec.RAW_BUDGET_BYTES);
                } catch (RuntimeException exception) {
                    notices.add(Notice.warning("Raw fields are unavailable: " + InspectionBuilder.describe(exception)));
                }
            }
            Level level = level(subject, access);
            long micros = TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - started);
            Capture capture = new Capture(options.side(), options.authority(),
                    level.dimension().location().toString(), level.getGameTime(), System.currentTimeMillis(),
                    (int) Math.min(Integer.MAX_VALUE, micros));
            return InspectionResult.ok(new Inspection(reference, identity, capture, built.diagnosis(), built.aspects(),
                    notices, raw));
        } catch (RuntimeException exception) {
            TotalDebug.LOGGER.error("Unable to inspect {}", reference.format(), exception);
            return InspectionResult.of(InspectionResult.Status.FAILED,
                    "Inspection failed: " + InspectionBuilder.describe(exception));
        }
    }

    private static Level level(ResolvedSubject subject, WorldAccess access) {
        Level level = switch (subject) {
            case ResolvedSubject.Block block -> block.level();
            case ResolvedSubject.Face face -> face.block().level();
            case ResolvedSubject.EntitySubject entity -> entity.entity().level();
            case ResolvedSubject.Stack stack -> stack.level();
            default -> null;
        };
        return level == null ? access.player().level() : level;
    }

    private static Object rawObject(ResolvedSubject subject) {
        return switch (subject) {
            case ResolvedSubject.Block block -> block.blockEntity() != null ? block.blockEntity() : block.state();
            case ResolvedSubject.Face face -> face.block().blockEntity() != null
                    ? face.block().blockEntity()
                    : face.block().state();
            case ResolvedSubject.Stack stack -> stack.stack();
            case ResolvedSubject.EntitySubject entity -> entity.entity();
            case ResolvedSubject.ItemType type -> type.item();
            case ResolvedSubject.Recipe recipe -> recipe.holder().value();
            default -> subject.ref().format();
        };
    }
}
