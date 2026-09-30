# Reload updates

What Companion does after the game reloads, and how it comes to do only what the reload changed. Proposed on 2026-09-29, cut down on 2026-09-30 to the concrete fixes. Built as a stack, merged on 2026-09-30: step 1 is [#105](https://github.com/Minecraft-TA/TotalDebug/pull/105), with its tabs kept current in one place in [#106](https://github.com/Minecraft-TA/TotalDebug/pull/106); step 2 is [#107](https://github.com/Minecraft-TA/TotalDebug/pull/107), step 5 [#108](https://github.com/Minecraft-TA/TotalDebug/pull/108); step 3 is deferred. Step 4 took the first way below as [#111](https://github.com/Minecraft-TA/TotalDebug/pull/111); the archive's cost is [#110](https://github.com/Minecraft-TA/TotalDebug/issues/110).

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

- **The catalog is captured again quietly.** After a resource reload Companion keeps the catalog it has and hears of the new one only when it differs, as after a pack that changes names or tints; a capture that fails is logged, Companion keeps its catalog, and the next request tries again. A catalog saved by an earlier run is told at once and checked the same way, since a pack enabled since may have changed its names.
- **The resource packs are named after every reload**, also unchanged, since the reload read the packs' files again, and Companion tells the resource side each time, as it does the datapacks after each data load. The views that list a mod's own files follow that too. Joining another world no longer names them again.
- **Answers go to the connection that asked**, as relayed answers already did.
- **The server** names the datapacks after each data load already (`OnDatapackSyncEvent`, after the new data is installed).
- Log lines say how long a capture took and whether it was told.

### 3. The catalog split: not now

After step 2 the catalog is read and indexed again only when a reload changed its names or tints: a language change or a pack with language files. What remains is the capture itself, about 150 ms on the test instance, in 5 ms slices after the loading overlay. Splitting the catalog into what a game run fixes and names and tints, and capturing the latter inside the reload, is taken up when a large pack shows the capture or the index slow; the log lines of step 2 tell.

### 4. The icon archive: an archive that holds the same is not told ([#111](https://github.com/Minecraft-TA/TotalDebug/pull/111))

Built on `claude/icon-archive` and stopped after four review rounds on 2026-09-30, without a PR. It named an archive by a key of the files on disk: the game's and NeoForge's versions, each enabled pack with the size and time of its files, and the fluids' looks, so the same key used the archive again, also in a later run.

Each round found real cases where the files on disk do not describe what the game has loaded: namespaces, overlays and filters are fixed when a pack is opened, a development mod merges several folders, links inside packs, archives written between reloads, and the fixes' own bookkeeping. A key of the disk predicts the game's state instead of reading it, which is what each round kept running into.

The ways on; the first was chosen on 2026-09-30, the others are kept in [#110](https://github.com/Minecraft-TA/TotalDebug/issues/110):

- **Rebuild after each reload, tell only a different archive.** The archive is written as today, on its own thread, and compared by the hash of its content with the one Companion has; an equal one is dropped and not told, so icons are not drawn again. A quick texture save asks for a rebuild. The game's own resources are the reference, and nothing is kept across runs. Recommended: small, and it removes the visible part, the icons drawn again.
- **Finish the key.** Take the key from the resource manager's own listing of winning resources after each reload, with the files' sizes and times as hints, and keep the stopped branch's reuse across runs. More rounds, and the most saving.
- **Read packs where they are** (below), which replaces the archive.
- **Later, a decision of its own:** whether Companion reads the packs where they are, with one reader for the Files tab and the icons, instead of the archive. It would need the game to name each pack's roots, including the overlays it selected, the launcher's assets and the pack filters, and a test against the game's own resolution.

### 5. `options.txt`

A key rebound in the game shows at once: Companion watches `options.txt` and compares the key assignments it parsed, so another option changed, such as the volume, tells nobody. Other files are watched when a page needs them.

## Tests

- Page loads per signal, shown and hidden (1).
- A failed client reload followed by the recovery reload; a reload started elsewhere (2).
- An answer that arrives after its connection ended (2).
- A catalog captured again the same is not told; a changed one is; a failed one keeps the catalog and retries (2).
- `options.txt` written with the assignments unchanged; a key rebound (5).

## Not in this

A general framework for game state: one message for every kind of state, a store with revisions, reload transactions, snapshots on reconnect and visit numbers. It was proposed and dropped on 2026-09-30: the problems measured are solved by the steps above with the messages and services there are, and A4 does not depend on it.
