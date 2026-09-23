package com.github.minecraft_ta.totalDebugCompanion.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;

/** Short, readable names for subjects before their inspection has arrived. */
public final class SubjectLabels {
    private SubjectLabels() {
    }

    public static String shortLabel(SubjectRef subject) {
        return switch (subject) {
            case SubjectRef.Block block -> "Block " + block.location().coordinates();
            case SubjectRef.Face face -> capitalize(face.side().id()) + " face " + face.location().coordinates();
            case SubjectRef.Entity entity -> "Entity " + entity.uuid().toString().substring(0, 8);
            case SubjectRef.HandStack hand -> capitalize(hand.hand().id()) + " hand";
            case SubjectRef.PlayerSlotStack slot -> "Inventory slot " + slot.slot();
            case SubjectRef.MenuSlotStack slot -> "Menu slot " + slot.slot();
            case SubjectRef.BlockSlotStack slot -> "Slot " + slot.slot() + " at " + slot.location().coordinates();
            case SubjectRef.DetachedStack stack -> path(stack.itemId());
            case SubjectRef.ItemType type -> path(type.itemId());
            case SubjectRef.Recipe recipe -> path(recipe.recipeId());
            case SubjectRef.Tag tag -> "#" + path(tag.tagId());
        };
    }

    private static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
