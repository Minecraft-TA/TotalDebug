# Reload updates

What Companion does after the game reloads, and how it comes to do only what the reload changed. Proposed on 2026-09-29, cut down on 2026-09-30 to the concrete fixes; step 1 is [#105](https://github.com/Minecraft-TA/TotalDebug/pull/105).

## Why

Measured on the test instance, one resource pack enabled from Companion's Packs tab:

| When | What arrives | What Companion redid |
|---|---|---|
| 0.8 s | The pack stack, from the reload listener | Every pack listener: the Packs tab, the Files tab joined again from every pack, the World page, the World node, every open resource editor |
| about 1.5 s | The change's answer, once the loading overlay finishes | The Apply bar closes |
| 3.2 s | The whole catalog, captured again once the overlay faded | The catalog read and indexed again; every page built from it, open or hidden; the whole project tree; the Files tab joined a second time |
| 8.1 s | A new 16 MB icon archive | Every icon drawn again |

The game reloads everything; that is Minecraft. What we did afterwards had four causes:

1. **The game reports that something happened, not what changed.** Every client reload recaptures the whole catalog (`TotalDebugClient.resourcesReloaded`) and writes the whole icon archive: `ResourceSnapshots.prepare` compares the resource manager's pack objects, which a reload creates anew, so it always finds a change.
2. **The catalog mixes what is fixed for a game run with what a reload changes.** Mods, configuration specs, registry ids, classes, links and key binding defaults are fixed once the game has loaded; names, sound subtitles, item tints and key names follow the language and the resource packs.
3. **Companion's signals said only "something changed".** One pack signal for resource packs, datapacks, joining a world and a disconnect; every open tab loaded on it, shown or not; every recorded change rebuilt the project tree.
4. **Each consequence of a reload travels on its own timing:** the overlay's minimum time, the overlay's fade before the capture, the archive written after the capture.

Found on the way:

- A texture saved the quick way leaves the icon archive as it was, so icons show the old pixels.
- At game start a saved catalog is reused when the runtime and language match, even when the resource packs changed since; Companion's restore does not check the language.
- A key rebound in the game's controls screen reaches Companion only when its page is shown again.
- A server configuration's path is captured with the catalog, so it names the world open at the capture.
- `CHANGE_RESULT` and `RELOAD_RESULT` go to the current connection rather than the one that asked.

## What holds

- Each visible page that shows what changed loads once per update; a hidden page loads once when it is shown; what an editor tab shows in the tab strip follows at once.
- State that did not change tells nobody.
- The game sends only what changed, in the messages it sends today.
- Not one screen update per reload: an icon archive may still finish after the rest.

## Steps

### 1. Companion's signals ([#105](https://github.com/Minecraft-TA/TotalDebug/pull/105))

Resource packs and datapacks tell their own listeners, only when they differ, and Companion's own writes of a selection or of the managed pack tell their side. Pages follow the side they show; hidden pages wait; the project tree refreshes the Modpack rows instead of every root; a record that changed nothing tells nobody.

The game still sends a new catalog and archive after every reload, so their pages still load then, once each and only while shown.

### 2. The game sends only what changed

- **The client captures after Minecraft applied the reload.** Minecraft applies reload listeners one after another in the order they were registered, and NeoForge registers the mods' after Minecraft's own (`Minecraft` constructor, `ClientHooks.initClientHooks`), so the mod's listener sees languages, sounds, models and item colours applied. The capture runs there in slices of 5 ms, as tasks of the reload, instead of waiting for the overlay to fade; measured on a large pack.
- **It publishes when the reload ended.** A reload the mod starts ends when the future of `reloadResourcePacks` completes. One started elsewhere, by the pack screen, F3+T or a language change, gives the mod no future; it ends when the loading overlay is gone, about a second later. A reload fails when a recovery reload starts before it ended; the mod already sees that (`ResourceReloads.reloaded`), and then publishes what the recovery leaves.
- **The server publishes after it installed the data.** `MinecraftServer.reloadResources` switches to the new resources, selects the packs and binds the tags after every listener finished; `OnDatapackSyncEvent` naming no player comes after that. A join fires it naming the player.
- **Only what changed is sent:** the catalog when its content differs from the one sent last, the datapacks when they differ.
- **Answers go to the connection that asked**; one for a connection that ended is dropped.
- Timing lines in the log for each step, to measure against the table above.

### 3. The catalog split

- The fixed part is captured once per runtime inventory and reused across starts.
- Names and tints (entry names, sound subtitles, item tints, key binding and category names, key names) are captured after every client reload and sent only when they differ. Companion lays them over the fixed part.
- Server configuration paths come from the world the game plays, not from the catalog.
- Companion's restore checks the language too.

### 4. The icon archive

- Rebuilt only when what it holds differs: the winning blockstates, models, textures and atlases, found by listing the resource manager, which reads no file. File sizes and times say where to look again; they are hints, not proof of a change.
- Fluid looks are read at every capture, since they come from mod code.
- A texture saved the quick way drops the renderer's cached models, textures and icons of that path, so the new pixels show.
- **Later, a decision of its own:** whether Companion reads the packs where they are, with one reader for the Files tab and the icons, instead of the archive. It would need the game to name each pack's roots, including the overlays it selected, the launcher's assets and the pack filters, and a test against the game's own resolution. Taken only if the archive is still slow after this step.

### 5. `options.txt`

A key rebound in the game shows at once: Companion watches `options.txt` and compares the key assignments it parsed, so another option changed, such as the volume, tells nobody. Other files are watched when a page needs them.

## Tests

- Page loads per signal, shown and hidden (1).
- A failed client reload followed by the recovery reload; a reload started elsewhere (2).
- An answer that arrives after its connection ended (2).
- A pack toggle without language files leaves the catalog unsent (3).
- A reload that changed no model or texture writes no archive; a quick texture save draws the new pixels (4).
- `options.txt` written with the assignments unchanged; a key rebound (5).

## Not in this

A general framework for game state: one message for every kind of state, a store with revisions, reload transactions, snapshots on reconnect and visit numbers. It was proposed and dropped on 2026-09-30: the problems measured are solved by the steps above with the messages and services there are, and A4 does not depend on it.
