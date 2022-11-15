package com.github.minecraft_ta.totaldebug.companionApp.script;

import net.minecraft.entity.player.EntityPlayer;

class Script {

	private final EntityPlayer owner;
	private final int ownerScriptId;
	private final Runnable cancel;

	public Script(EntityPlayer owner, int ownerScriptId, Runnable cancel) {
		this.owner = owner;
		this.ownerScriptId = ownerScriptId;
		this.cancel = cancel;
	}

	public EntityPlayer getOwner() {
		return owner;
	}

	public Runnable getCancel() {
		return cancel;
	}

	public int getOwnerScriptId() {
		return ownerScriptId;
	}
}