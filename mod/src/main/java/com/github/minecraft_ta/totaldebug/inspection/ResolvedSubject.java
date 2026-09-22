package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Objects;

/**
 * A subject reference bound to live game objects. Instances are only valid on the thread that owns the world and
 * only for the duration of one inspection.
 */
public interface ResolvedSubject {
    SubjectRef ref();

    record Block(SubjectRef.Block ref, Level level, BlockPos pos, BlockState state, BlockEntity blockEntity)
            implements ResolvedSubject {
        public Block {
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(level, "level");
            Objects.requireNonNull(pos, "pos");
            Objects.requireNonNull(state, "state");
        }
    }

    record Face(SubjectRef.Face ref, Block block, Direction side) implements ResolvedSubject {
        public Face {
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(block, "block");
            Objects.requireNonNull(side, "side");
        }
    }

    /**
     * A copy of a stack. {@code owner} links to where it lives, when it has a location; {@code level} is the world
     * it was read from, or null for a detached stack.
     */
    record Stack(SubjectRef.StackRef ref, ItemStack stack, String location, Link owner, Level level)
            implements ResolvedSubject {
        public Stack {
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(stack, "stack");
            Objects.requireNonNull(location, "location");
        }
    }

    record EntitySubject(SubjectRef.Entity ref, Entity entity) implements ResolvedSubject {
        public EntitySubject {
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(entity, "entity");
        }
    }

    record ItemType(SubjectRef.ItemType ref, Item item, Level level) implements ResolvedSubject {
        public ItemType {
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(item, "item");
        }
    }

    record Recipe(SubjectRef.Recipe ref, RecipeHolder<?> holder, Level level) implements ResolvedSubject {
        public Recipe {
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(holder, "holder");
        }
    }

    record Tag(SubjectRef.Tag ref) implements ResolvedSubject {
        public Tag {
            Objects.requireNonNull(ref, "ref");
        }
    }
}
