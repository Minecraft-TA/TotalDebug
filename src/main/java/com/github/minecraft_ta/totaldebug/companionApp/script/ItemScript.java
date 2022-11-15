package com.github.minecraft_ta.totaldebug.companionApp.script;

import net.minecraft.entity.player.EntityPlayer;

public class ItemScript extends Script {

	public ItemScript(EntityPlayer owner, int ownerScriptId, Runnable cancel) {
		super(owner, ownerScriptId, cancel);
	}
}
