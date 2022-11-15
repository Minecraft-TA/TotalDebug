package com.github.minecraft_ta.totaldebug.companionApp.script;

import net.minecraft.entity.player.EntityPlayer;

public class TileEntityScript extends Script{

	private final int x;
	private final int y;
	private final int z;

	public TileEntityScript(EntityPlayer owner, int ownerScriptId, Runnable cancel, int x, int y, int z) {
		super(owner, ownerScriptId, cancel);
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public int getX() {
		return x;
	}

	public int getY() {
		return y;
	}

	public int getZ() {
		return z;
	}

}
