package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import java.util.Locale;

/** Conversions between world positions and subject references, and chunk-safety checks. */
public final class Locations {
    private Locations() {
    }

    public static SubjectRef.BlockLocation location(Level level, BlockPos pos) {
        return new SubjectRef.BlockLocation(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
    }

    public static SubjectRef.Block block(Level level, BlockPos pos) {
        return new SubjectRef.Block(location(level, pos));
    }

    public static SubjectRef.Face face(Level level, BlockPos pos, Direction side) {
        return new SubjectRef.Face(location(level, pos), side(side));
    }

    public static BlockPos pos(SubjectRef.BlockLocation location) {
        return new BlockPos(location.x(), location.y(), location.z());
    }

    public static ResourceKey<Level> dimension(SubjectRef.BlockLocation location) {
        return ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.parse(location.dimension()));
    }

    public static SubjectRef.BlockSide side(Direction direction) {
        return SubjectRef.BlockSide.valueOf(direction.name());
    }

    public static Direction direction(SubjectRef.BlockSide side) {
        return Direction.valueOf(side.name());
    }

    /** {@code overworld 0 64 0}; other namespaces keep their full dimension id. */
    public static String describe(Level level, BlockPos pos) {
        return dimensionName(level.dimension().location()) + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    public static String dimensionName(ResourceLocation dimension) {
        return dimension.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? dimension.getPath() : dimension.toString();
    }

    /** The lower-case side name, such as {@code west}. */
    public static String sideName(Direction direction) {
        return direction.getName().toLowerCase(Locale.ROOT);
    }

    /** Where a neighbor lies relative to a block, such as {@code below} or {@code to the west}. */
    public static String relative(Direction direction) {
        return switch (direction) {
            case DOWN -> "below";
            case UP -> "above";
            default -> "to the " + sideName(direction);
        };
    }

    /**
     * Whether every chunk within {@code radius} blocks of {@code pos} is loaded, so reading that area cannot load a
     * chunk synchronously.
     */
    public static boolean areaLoaded(Level level, BlockPos pos, int radius) {
        if (level.isOutsideBuildHeight(pos)) {
            return false;
        }
        int minChunkX = (pos.getX() - radius) >> 4;
        int maxChunkX = (pos.getX() + radius) >> 4;
        int minChunkZ = (pos.getZ() - radius) >> 4;
        int maxChunkZ = (pos.getZ() + radius) >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false) == null) {
                    return false;
                }
            }
        }
        return true;
    }
}
