# Game facts

Design for knowing exactly what changed in the game, and updating only that in Companion. Proposed on 2026-09-29, revised on 2026-09-30 after review; not built. It follows [CHANGE_PIPELINE.md](CHANGE_PIPELINE.md), which changes the game, and comes before A4 of the [roadmap](ROADMAP.md), whose categories register their facts here.

## Why

Measured on the test instance, one resource pack enabled from Companion's Packs tab:

| When | What arrives | What Companion redoes |
|---|---|---|
| 0.8 s | The pack stack, from the reload listener | Every pack listener: the Packs tab, the Files tab joined again from every pack, the World page, the World node, every open resource editor |
| about 1.5 s | The change's answer, once the loading overlay finishes | The Apply bar closes |
| 3.2 s | The whole catalog, captured again once the overlay faded | The catalog read and indexed again; every page built from it, open or hidden: Mods, Content, Key bindings, Logs, World, Configuration (every config file), definition pages; the whole project tree; the Files tab joined a second time |
| 8.1 s | A new 16 MB icon archive | Every icon drawn again |

The game reloads everything; that is Minecraft. What we do afterwards has four causes:

1. **The game reports that something happened, not what changed.** Every client reload recaptures the whole catalog (`TotalDebugClient.resourcesReloaded`) and writes the whole icon archive: `ResourceSnapshots.prepare` compares the resource manager's pack objects, which a reload creates anew, so it always finds a change.
2. **The catalog mixes what is fixed for a game run with what a reload changes.** Mods, configuration specs, registry ids, classes, links and key binding defaults are fixed once the game has loaded. Names, sound subtitles, item tints and key names follow the language and the resource packs.
3. **Companion's signals say only "something changed".** `GamePacks.addStackListener` is one signal for resource packs, datapacks, what the game plays and a disconnect. `PackCatalogService` tells every capture, `ChangeRecord` every record, even one that changed nothing. Every subscriber reads everything again, whether its page is shown or not, and each change record or catalog reloads every node the project tree ever loaded.
4. **One reload is not one step.** Its consequences travel as separate messages, each on its own timing: the overlay's minimum time, the overlay's fade before the capture, the archive written after the capture. The screen changes in waves for seconds after the game is done.

The icon archive also copies files that are already on disk: every reload, the mod copies the winning blockstates, models, textures and atlases out of the Minecraft jar, the mod jars, the resource packs and the launcher's assets into one zip, because Companion's renderer reads only that zip. The Files tab meanwhile reads the packs where they are, so Companion has two ways of reading packs.

Found on the way, fixed by the layers below:

- A texture saved the quick way leaves the icon archive as it was, so icons show the old pixels.
- At game start a saved catalog is reused when the runtime and language match, even when the resource packs changed since; Companion's restore does not check the language either.
- A key rebound in the game's controls screen reaches Companion only when its page is shown again; nothing watches `options.txt`, the configuration files, `level.dat` or the logs.
- A server configuration's path is captured with the catalog, so it names the world open at the capture.
- The Files tab does not follow a resource pack selection written to `options.txt`; the Changes page does not follow the catalog.
- `ConfigPanel` inside a mod page never unsubscribes from the game location.
- `CHANGE_RESULT` and `RELOAD_RESULT` go to the current connection rather than the one that asked.
- The Files tab reads neither the packs of the launcher's assets, such as Programmer Art, nor a pack's overlays and filters.

## Facts

A fact is one named piece of game state that Companion shows. It has:

- a **key**: its kind and its scope, which is the game client, a visit of a world, or a file;
- a **state**: preparing, with what it waits for; ready, with its value, inline or as a file; or failed, with why. The preparing and failed states of today's `PREPARED_FILE` are these.
- a **revision**: the hash of the value as Companion shows it, not of the file or message it came in. Changing the volume in `options.txt` is no new revision of the key assignments.

Whoever owns a fact publishes it only when its revision differs from the one it published last. Companion keeps each fact and tells subscribers only of a new revision or state.

| Fact | Owner | Value | Changes when | Revision |
|---|---|---|---|---|
| Runtime | Game client | The runtime inventory: modules, sources | The game restarts with other mods | Inventory id |
| Catalog | Game client | Mods, configuration specs, registry ids, classes, links and facts, key binding defaults and contexts | As Runtime | Inventory id |
| Names and tints | Game client | Registry entry names, sound subtitles, item tints, key binding and category names, key names | A client reload | Hash of the values |
| Fluid looks | Game client | Each fluid's texture, tint and light, read from mod code | A client reload | Hash of the values |
| Resource packs | Game client | Selection and order, the packs available and their flags, each enabled pack's roots and filter (see [Reading packs](#reading-packs)) | A selection, a rescan of the pack folders, a client reload | Hash of the values |
| Exported pack | Game client | The files of a pack that has no files of its own, as an archive | A client reload | Hash of the content |
| Playing | Game client | Menu, a singleplayer world, a server; the visit number | Join, leave | The value |
| World datapacks | The world's server | The stack, or why the player may not change it | A data reload, a selection, a permission change | Hash of the values |
| Server access | The world's server | Whether scripts and world changes are allowed, or why not | Join, a permission or policy change | The value |
| Key assignments | `options.txt` | The key of each binding | The file is written | Hash of the parsed assignments |
| Configuration values | Each file in `config`, a world's `serverconfig`, `defaultconfigs` | Its settings | The file is written | Hash of the parsed values, without comments or layout |
| Configuration in the game | Game client, the world's server | Which file's values the game has loaded, by their hash | NeoForge loads or reloads the file (`ModConfigEvent`) | The hash |
| World file | A world's `level.dat` | Game rules, the datapacks of a closed world | The file is written | Hash of those values |
| Logs | `logs`, `crash-reports` | The files, their size and time | A file is added or grows | Hash of the list |
| Change record | Companion | Recorded changes | The pipeline records or drops a change that differs | A counter of real changes |

A world's facts are scoped by the world's identity and the visit: `PLAYING` numbers each join. A visit has its own connection to the server, so the game client stamps each message it relays with the visit of the connection it arrived on, not the visit current when it is forwarded, and drops messages of a connection whose visit ended. A message of an earlier visit, such as one sent before the player left and rejoined the same world, therefore never counts for the new one.

Later categories add facts rather than signals: recipes and tags (B1) belong to the world's server and change with a data reload; game options (B2) are the rest of `options.txt`; biomes and other registries of a world (B4) change with the visit. Live values (C2) change continuously and are streams, not facts; they share how pages subscribe and wait while hidden, but not revisions or reload steps.

### Derived in Companion

Some state is computed from facts, again only when a fact it reads has a new revision and a page shows it:

| Derived | From |
|---|---|
| Catalog index | Catalog, Names and tints (names laid over the ids, then sorted) |
| The joined resources of the Files tab | Resource packs, World datapacks, Catalog (mod files), the files of the packs |
| The icon renderer | Resource packs, the files of the packs, Exported packs, Fluid looks |
| The server configuration files of the open world | Playing |
| Tree counts | The facts of each node |

## Reloads

A reload is a transaction of its owner, the game client or a world's server, with a start and exactly one outcome.

### The client

- **Start.** A `PreparableReloadListener` of the mod: Minecraft calls its `reload` as it creates a reload (`SimpleReloadInstance`), for every reload: the pack screen, F3+T, a language change, a server's pack, Companion. The mod sends `RELOADING` with a new reload id and the cause where it knows one.
- **Capture.** In that listener's apply step. Minecraft applies listeners one after another in the order they were registered, and NeoForge registers the mods' after Minecraft's own (`Minecraft` constructor, `ClientHooks.initClientHooks`), so languages, sounds, models and item colours are applied by then. Names and tints are captured in slices of 5 ms, as today, but as tasks of the reload: the listener's future completes after the last slice, so the reload waits for them instead of the capture waiting for the overlay to fade. The captured facts are held by the mod until the outcome.
- **Outcome.** The reload's own completion, which Minecraft reports when its loading overlay finishes (`Minecraft.reloadResourcePacks`):
  - **Settled:** the mod publishes the held facts whose revision changed, then `SETTLED` with the keys that changed.
  - **Failed:** a listener failed, possibly one after ours. The held facts are dropped and the mod sends `FAILED` with the reason. Minecraft then turns off the packs it may turn off and starts a recovery reload, a new transaction; a recovery that fails too sends the game to the title screen, which ends with a disconnect or `PLAYING`.
  - The future `reloadResourcePacks` returns completes only on success; on a failure Minecraft starts the recovery reload and never completes it. The mod already fails its own pending reloads then: the recovery's listener finds only the required packs selected (`ResourceReloads.reloaded`). A reload therefore fails when a recovery reload starts before it settled.
  - A reload the mod starts, a pack change or Companion's `RELOAD`, settles when that future completes.
  - A reload started elsewhere, by the pack screen, F3+T or a language change, gives the mod no future. It settles when the loading overlay is gone, about a second after Minecraft finished it. Reading its exact end would need an access transformer on `LoadingOverlay`, which is not worth a second.
- **Queued.** A reload asked for while one runs waits until the overlay is gone, then runs as one (`Minecraft.pendingReload`). It is its own transaction and starts after the first has its outcome.
- **Quick reloads** of a language file or a texture put in place are transactions of the mod's own, with their outcome known at once; they recompute only what they touch: Names and tints for a language file, nothing for a texture, whose pixels Companion reads from the file it wrote.

### The world's server

- **Start.** A listener added through `AddReloadListenerEvent`, whose `reload` the server calls as the data reload starts.
- **Outcome.** The server installs the new data only after every listener finished: it switches to the new resources, sets the selected packs and the world's data configuration, binds the tags, then calls `PlayerList.reloadResources` (`MinecraftServer.reloadResources`). A listener is therefore too early. `OnDatapackSyncEvent`, fired in `PlayerList.reloadResources`, is after the install and settles the transaction; the facts are computed there. A failed reload installs nothing and fires nothing. The server's own reloads, a datapack change or Companion's data reload, hold the future `reloadResources` returns, so their outcome, failure included, is exact. A reload typed as `/reload` or `/datapack` opens no transaction: its facts are all computed at the `OnDatapackSyncEvent` that names no player, which a join, naming the player, does not, and sent together, and when it fails nothing changed, so there is nothing to tell. The status bar shows only the server's own reloads.

### Companion

- **At most one open transaction per owner.** `RELOADING` of an owner with one open ends the open one as superseded; the game never does this, but a lost message must not leave a transaction open.
- **Held until the outcome.** Facts of an owner that arrive while its transaction is open are held, and at the outcome told to subscribers once, on the Swing thread, with the keys that changed. A failed transaction releases what arrived, which is what the game holds after the failure.
- **The status bar** shows "Reloading resources" or "Reloading data" beside Game while one is open.
- **A change a reload applies is answered after the outcome**: the resource packs after the client's, a world's datapacks after its server's. The Apply bar, the pack list and the Files tab change in one step; a failed reload fails the change with its reason, as today.
- **Disconnect** ends open transactions as interrupted and drops what they held; the game's facts become unknown, and pages fall back to the files as they do today.
- **A guard:** a transaction open for more than a minute ends as interrupted and is logged. What it held is dropped, not taken as settled, and Companion asks the owner for a new snapshot.

### Snapshots

When a session opens, each owner sends its facts as a snapshot: `SNAPSHOT` with the owner and the keys it will send, the facts, then `SNAPSHOT_END`. Facts of that owner that the snapshot does not name are removed. A transaction open at that moment is named in `SNAPSHOT_END`, and what follows is held until its outcome. This replaces the replay of prepared files and the pack stack sent again on every `PLAYING`.

### Late work

Only an Exported pack is built after the outcome. Its fact carries the revision of the Resource packs it was built for, and Companion ignores it when that is no longer current.

## Reading packs

Companion reads packs where they are, with one reader for the Files tab and the icon renderer. The icon archive and `ResourceSnapshots` go.

- **The game says where each pack is, not what it holds.** The Resource packs fact names, for each enabled pack, its roots, highest first: the overlay folders the game selected for its version, then the base. A root is:
  - a folder;
  - a zip or jar, with a folder inside it where the pack starts;
  - the launcher's assets: the asset index and its objects folder, through which vanilla's language files and sounds and the built-in packs are found. Programmer Art and High Contrast are zips inside the assets; in a development run they are a folder beside the index (`ClientPackSource.findExplodedAssetPacks`). To be confirmed on a launcher install before layer 4.
  - exported: a pack the reader cannot reproduce from roots, whose files the game writes as an Exported pack. The game reads roots only from the pack classes it knows to be plain files (folder, zip or jar packs, their overlays, the vanilla pack); every other class is exported, such as a pack a mod builds in memory or one that transforms or generates files it also keeps on disk.
  
  Each pack also carries its `filter`, which hides files of the packs below it. The roots come from the pack's own `PackResources` in the game, so which overlays apply is the game's decision, not a copy of it.
- **One reader.** The Files tab and the renderer resolve a path the same way: the highest root that has it wins, filters of higher packs hide lower copies, atlases combine across packs, and a `.mcmeta` counts only from the pack that supplies its image or one above it. `ResourcePackStack` already does all but filters.
- **Tested against the game.** Fixture packs with overlays, filters, `.mcmeta` above and below its image, and atlases in several packs; the game's resource manager resolves them in a development run and writes what it found, and Companion's reader must find the same. Run again for every Minecraft version.
- **File times are hints.** Listings, parsed models, textures and drawn icons are cached by path, size and modification time; a changed time or size makes the reader look again. A time within two seconds of when it was read is not trusted, since a write in the same second leaves it unchanged. No content hash is taken to decide whether to look; one is taken of what a page shows to decide whether to tell it.
- **Known writes invalidate.** A file Companion saves or reverts, and a pack file the watcher reports, drops every cached listing, model, texture and icon drawn from that path, whatever its size and time. A drawing begun before the drop is discarded when it finishes.
- **One renderer per stack.** A new Resource packs revision builds a new renderer once every root it names can be read, including its Exported packs; the renderer before stays until then and is replaced in one step. A stack replaced before its renderer is ready is dropped. When a root cannot be read, the renderer before stays and the icon views say which pack is missing.
- **Disk, not memory.** Companion shows the files as they are, which the game only takes up with its next reload, as the Files tab does today. A texture saved the quick way is therefore drawn at once.
- **Without a game**, the stack comes from `options.txt` as the Files tab builds it today, and the assets from the roots the game named last, kept in the project's state.

## What each case updates

| Case | Facts with a new revision | What Companion updates |
|---|---|---|
| A resource pack enabled, without language files | Resource packs | The Packs tab, the Files tab, notices of open resource editors, icons if the pack draws items |
| A pack with language files enabled | Resource packs, Names and tints | As above, and names on the Content, mod, definition and search pages |
| Language changed | Names and tints | Names |
| F3+T with nothing changed | None | The status bar while it runs |
| A texture saved the quick way | None from the game; the file Companion wrote | Icons using it, the editor |
| A model saved, full reload | Names and tints only if a tint changed | Icons using it, the editor |
| A reload that fails | What the game holds after it | Pages showing those; the change fails with the reason |
| A key rebound in the game | Key assignments | The Key bindings pages, the Changes page |
| The volume changed in the game | None | Nothing |
| `/reload` | World datapacks, only if they differ | The World page, the data part of the Files tab |
| Joining a world | Playing, World datapacks, Server access | The World node and page, server configuration files, the data part of the Files tab |
| A configuration setting changed | That file's values | Views of that file, the Changes page |
| The game restarted with the same mods | Names and tints and Fluid looks, captured once, told only if they differ | Nothing else |

## Companion

- **Subscriptions name facts.** A page follows the facts it reads, such as the Files tab following Resource packs, World datapacks and Catalog, instead of a service's catch-all listener. A subscriber is told once per outcome, with the keys that changed.
- **Hidden pages wait.** A fact that changes marks a hidden page stale; it loads when shown (`PageLoader`). Today every open tab loads at once.
- **The project tree refreshes the nodes whose facts changed**, never every loaded node (`reloadProfile`).
- **Nothing is told that did not change:** a change recorded with its value unchanged, a resource save that wrote nothing, a fact equal to the last.
- **The fact store** is one per project, next to `GameLocation`, and replaces the listener lists of `GamePacks`, `PackCatalogService` and `ItemIconService`. `GameLocation` stays the answer to where the game is; Playing is one of its inputs.

## Files

Facts kept in files the game does not announce are watched by Companion: `options.txt`, `config`, `defaultconfigs`, the open world's `serverconfig` and `level.dat`, `logs` and `crash-reports`. One watcher per open project:

- watches the folders, so a file replaced by a rename, as the game and Companion write, is seen;
- waits 300 ms after the last event of a file, as `ExternalEdits` does, then parses it and compares the revision of what the views show;
- turns a deleted file into an absent fact, and a file that does not parse into a failed fact with the reason, keeping the last value shown; it parses the file again after 1, 5 and 30 seconds when no event comes, and at every event after;
- reads every watched file again when the system reports lost events.

It works with the game closed, and catches the game, Companion and other editors alike. What only the game can tell, that it loaded a file's values, is Configuration in the game, which `ConfigChanges` uses instead of inferring it.

## Protocol

| Message | Direction | Content |
|---|---|---|
| `FACT` | Game or server to Companion | Key, state, revision, value or file; typed by the fact's kind |
| `RELOADING` | Game or server to Companion | Owner, reload id, cause |
| `SETTLED`, `FAILED` | Game or server to Companion | Owner, reload id; the keys that changed, or the reason |
| `SNAPSHOT`, `SNAPSHOT_END` | Game or server to Companion | Owner, the keys that follow; a reload still open |

`FACT` replaces `PACK_STACK`, `DATAPACKS`, `PLAYING`, `SERVER_SCRIPTS` and `PREPARED_FILE`. A server's messages travel inside `FROM_SERVER` as today, stamped with the visit by the game client. Each fact kind registers its codec on both sides, so a category adds facts without a new message; A4 builds its registration on this. Requests and answers stay messages: `CHANGE`, `RELOAD`, `DATAPACKS_REQUEST`; answers carry the connection number they were asked on.

## Storage

- `runtime/catalog.json` keeps the Catalog only, captured once per runtime inventory. Names and tints are written beside it by revision, so Companion restores the last ones with no game running.
- `cache/inspection-previews` goes. Exported packs are kept in `cache/exported-packs` by content hash, those of the current stack and the most recent up to a size limit; one a renderer holds open is removed after it lets go.
- The roots the game named last are kept in the project's state for use without a game.
- [STORAGE.md](STORAGE.md) changes with it. Old files are not migrated.

## Order of work

Each layer is correct on its own and says what it achieves by then. Layers split further where they grow past what one review can hold.

1. **Companion's consumers, no protocol change.** Separate signals for resource packs, datapacks and Playing; hidden pages wait; the tree refreshes its nodes; no-op notifications go; the missing follows and the `ConfigPanel` leak are fixed. Achieves: a signal loads each shown page once and no hidden one; the World page and node no longer follow resource packs; a change record no longer reloads the tree. The game still sends a new catalog and archive after every reload, so their pages still reload then.
2. **The reload lifecycle, specified and built.** `FACT`, `RELOADING`, the outcomes, snapshots, visits, answers bound to their connection; the fact store with notifications held until the outcome; the status bar; pack changes answered after the outcome; the state messages move onto `FACT`. One protocol version. Achieves: one screen update per reload, and a reload that changed nothing redraws nothing, since the catalog and archive are told only when their content differs; the game still does the work.
3. **The catalog split.** Catalog and Names and tints, the latter captured in slices inside the reload and measured on a large pack; server configuration paths from Playing; the index lays names over ids. Achieves: a pack without language files leaves the catalog's pages alone; the catalog is captured once per runtime.
4. **Pack roots and one reader for the Files tab.** Roots, overlays, filters and the launcher's assets in the Resource packs fact; the reader; the fixture tests against the game. Achieves: the Files tab shows what the game uses, built-in packs and overlays included.
5. **The renderer on the reader.** One renderer per stack, Exported packs, the icon archive and `ResourceSnapshots` removed. Achieves: no archive at a reload or start; a quick texture save drawn at once.
6. **File facts.** The watcher, revisions of parsed values, Configuration in the game into `ConfigChanges`. Achieves: a key rebound in the game shows at once; the volume changed shows nothing.
7. **Registration**, with A4: a category registers its fact kinds, codecs and the pages that follow them.

## Tests

Page-load counts catch work done twice, not state left stale. Each layer adds the tests of what it builds:

- counts of loads per page and signal, shown and hidden (1);
- a failed reload followed by the recovery reload: the change fails with the reason, and the facts end as the game holds them (2);
- reconnecting while a reload is open: the snapshot, then the reload's outcome (2);
- leaving and rejoining the same world with a message of the first visit still on its way (2);
- the outcome guard, and a disconnect during a transaction (2);
- a stack replaced before its renderer was ready, and an Exported pack built for a stack no longer current (5);
- a file written with the values shown unchanged: comments, the volume, a replace by rename with the same content (6);
- a deleted file, a file that does not parse and then does, lost watcher events (6);
- the fixture packs resolved by the game and by the reader (4).

## Decisions open

| Decision | Recommendation |
|---|---|
| One `FACT` envelope replacing the state messages, or new messages only for the new facts | One envelope, with typed values and the lifecycle above |
| A reload's facts held until its outcome, or shown as each arrives | Held, with the rules above |
| Packs read where they are, from roots the game names, or one archive per pack built by the game | Read where they are: nothing is copied, a save shows at once, and the Files tab and icons read packs one way |
| Files watched by Companion, or reported by the game | Watched, with the rules above |
| Where it goes in the roadmap | Between A3 and A4, which registers facts |

## Not in this

- Live values of C2, which are streams.
- Showing in a view that the game has not taken up a file yet; Configuration in the game makes it possible.
