# Game facts

Design for knowing exactly what changed in the game, and updating only that in Companion. Proposed on 2026-09-29, not built. It follows [CHANGE_PIPELINE.md](CHANGE_PIPELINE.md), which changes the game, and comes before A4 of the [roadmap](ROADMAP.md), whose categories would register their facts here.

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
2. **The catalog mixes what is fixed for a game run with what a reload changes.** Mods, configuration specs, registry ids, classes, links and key binding defaults are fixed once the game has loaded. Only names, sound subtitles, item tints and key names follow the language and the resource packs.
3. **Companion's signals say only "something changed".** `GamePacks.addStackListener` is one signal for resource packs, datapacks, what the game plays and a disconnect. `PackCatalogService` tells every capture, `ChangeRecord` every record, even one that changed nothing. Every subscriber reads everything again, whether its page is shown or not, and each change record or catalog reloads every node the project tree ever loaded.
4. **One reload is not one step.** Its consequences travel as separate messages, each on its own timing: the overlay's minimum time, the overlay's fade before the capture, the archive written after the capture. The screen changes in waves for seconds after the game is done.

Found on the way, fixed by the layers below:

- A texture saved the quick way leaves the icon archive as it was, so icons show the old pixels.
- At game start a saved catalog is reused when the runtime and language match, even when the resource packs changed since; Companion's restore does not check the language either.
- A key rebound in the game's controls screen reaches Companion only when its page is shown again; nothing watches `options.txt`, the configuration files, `level.dat` or the logs.
- A server configuration's path is captured with the catalog, so it names the world open at the capture.
- The Files tab does not follow a resource pack selection written to `options.txt`; the Changes page does not follow the catalog.
- `ConfigPanel` inside a mod page never unsubscribes from the game location.
- `CHANGE_RESULT` and `RELOAD_RESULT` go to the current connection rather than the one that asked.

## Facts

A fact is one named piece of game state that Companion shows. It has:

- a **key**: its kind and its scope, which is the game client, a world by its identity, or a file;
- a **value**, inline or as a file;
- a **revision**: the hash of its content, or a key that stands for it, such as the runtime inventory id.

Whoever owns a fact publishes it only when its revision differs from the one it published last. Companion keeps each fact's value and revision and tells subscribers only of a new revision.

| Fact | Owner | Content | Changes when | Revision |
|---|---|---|---|---|
| Runtime | Game client | The runtime inventory: modules, sources | The game restarts with other mods | Inventory id |
| Catalog | Game client | Mods, configuration specs, registry ids, classes, links and facts, key binding defaults and contexts | As Runtime | Inventory id |
| Names and tints | Game client | Registry entry names, sound subtitles, item tints, key binding and category names, key names | The language or the resource packs change | Content hash |
| Fluid looks | Game client | Each fluid's texture, tint and light | As Runtime | Inventory id |
| Resource packs | Game client | Selection and order, the packs available, their flags, each pack's layer key and filter | A selection, a rescan of the pack folders | Content hash |
| Pack layer | Game client | One pack's blockstates, models, textures, atlases and their `.mcmeta`, as one archive | The pack's files change | Pack id and stamp (see [Pack layers](#pack-layers)) |
| Playing | Game client | Menu, a singleplayer world, a server | Join, leave | The value |
| World datapacks | The world's server | The stack, or why the player may not change it | A data reload, a selection, a permission change | Content hash |
| Server access | The world's server | Whether scripts and world changes are allowed, or why not | Join, a permission or policy change | The value |
| Key assignments | `options.txt` | The current key of each binding | The game or Companion saves the file | File hash |
| Configuration values | Each file in `config`, a world's `serverconfig`, `defaultconfigs` | Its settings | The file is written | File hash |
| World file | A world's `level.dat` | Game rules, the datapacks of a closed world | The file is written | File hash |
| Logs | `logs`, `crash-reports` | The files and what they hold | A file is added or grows | File size and time |
| Change record | Companion | Recorded changes | The pipeline records or drops one | A counter of real changes |

Later categories add facts rather than signals: recipes and tags (B1) belong to the world's server and change with a data reload; game options (B2) are `options.txt`; biomes and other registries of a world (B4) change when the game joins it. Live values (C2) change continuously and are streams, not facts; they share how pages subscribe and wait while hidden, but not revisions or reload steps.

### Derived in Companion

Some state is computed from facts. It is computed again only when a fact it reads has a new revision, and only while a page shows it:

| Derived | From |
|---|---|
| Catalog index | Catalog, Names and tints (names laid over the ids, then sorted) |
| The joined resources of the Files tab | Resource packs, World datapacks, Catalog (mod files), the stamps of folder packs |
| The icon renderer | Pack layers in the order Resource packs names, Fluid looks |
| The server configuration files of the open world | Playing |
| Tree counts | The facts of each node |

## Reloads are one step

A reload is a transaction of its owner, the game client or a world's server:

1. **Started.** The owner sends `RELOADING` with an id and its cause. The game client registers a `PreparableReloadListener`, whose `reload` Minecraft calls as it creates a reload (`SimpleReloadInstance`), for every reload: the pack screen, F3+T, a language change, a server's pack, Companion. The server does the same through `AddReloadListenerEvent`. No overlay timing is involved.
2. **Recomputed.** In the apply phase of that listener, the owner computes each fact a reload can change and compares its revision. Minecraft applies listeners one after another in the order they were registered, and NeoForge registers the mods' after Minecraft's own (`Minecraft` constructor, `ClientHooks.initClientHooks`), so languages, sounds, models and item colours are already applied. Names and tints take about 150 ms on the client thread while the loading overlay is shown anyway.
3. **Settled.** The owner publishes the facts whose revision changed, then `SETTLED` with the reload's id and the keys that changed. This is before the overlay finishes, not seconds after it faded.

Companion holds the facts of an owner that arrive between `RELOADING` and `SETTLED` and tells subscribers once, at `SETTLED`, on the Swing thread, with the keys that changed. Meanwhile the status bar shows "Reloading resources" beside Game. A disconnect ends open transactions and tells what arrived.

- **Slow facts come after.** A pack layer that must be built, for a new or edited pack, is published when it is ready; `SETTLED` names the layers still being built. The renderer keeps the layers it has until then, so icons change once, to the new ones.
- **A change a reload applies is answered after `SETTLED`**, the resource packs and a world's datapacks. The Apply bar, the pack list and the Files tab then change in one step.
- **Quick reloads are transactions too**, recomputing what they touch: a language file, Names and tints; a texture put in place, the managed pack's layer.

## What each case updates

| Case | Facts with a new revision | What Companion updates |
|---|---|---|
| A resource pack without language files, models or textures enabled | Resource packs | The Packs tab, the Files tab, notices of open resource editors |
| Programmer Art enabled | Resource packs (order of layers) | As above, and icons. Its layer is built once, then reused |
| A pack with language files enabled | Resource packs, Names and tints | As above, and names on the Content, mod, definition and search pages |
| Language changed | Names and tints | Names |
| F3+T with nothing changed | None | Nothing but the status bar while it runs |
| A texture saved the quick way | The managed pack's layer | Icons, the editor |
| A model saved, full reload | The managed pack's layer, Names and tints only if a tint changed | Icons, the editor |
| A key rebound in the game | Key assignments | The Key bindings pages, the Changes page |
| `/reload` | World datapacks, only if they differ | The World page, the data part of the Files tab |
| Joining a world | Playing, World datapacks, Server access | The World node and page, server configuration files, the data part of the Files tab |
| A configuration setting changed | That file's values | Views of that file, the Changes page |
| The game restarted with the same mods | Names and tints, captured once | Nothing else: the catalog and the layers are reused |

## Companion

- **Subscriptions name facts.** A page follows the facts it reads, such as the Files tab following Resource packs, World datapacks and Catalog, instead of a service's catch-all listener. A subscriber is told once per settled reload, with the keys that changed.
- **Hidden pages wait.** A fact that changes marks a hidden page stale; it loads when shown (`PageLoader`). Today every open tab loads at once.
- **The project tree refreshes the nodes whose facts changed**, never every loaded node (`reloadProfile`).
- **Nothing is told that did not change:** a change recorded with its value unchanged, a resource save that wrote nothing, a report equal to the last.
- **The fact store** is one per project, next to `GameLocation`, and replaces the listener lists of `GamePacks`, `PackCatalogService` and `ItemIconService`. `GameLocation` stays the answer to where the game is; Playing is one of its inputs.

## Files

Facts kept in files the game does not announce are watched by Companion: `options.txt`, the configuration folders, the open world's `level.dat`, the logs. One watcher per project, settling for 300 ms as `ExternalEdits` does, turns a written file into a new revision of its fact. It works with the game closed, and catches the game, Companion and other editors alike.

The game adds only what the files cannot say: that it loaded a configuration file (`ModConfigEvent.Reloading`), which tells `ConfigChanges` that the game uses the new value, instead of inferring it.

## Pack layers

The icon archive becomes one archive per pack, kept by its key, instead of one archive of the winning files written after every reload.

- **Key:** the pack's id and a stamp. An archive pack, zip or jar: its path, size and modification time. A folder pack: a hash of the path, size and modification time of each file under `assets/*/blockstates`, `models`, `textures` and `atlases`. Vanilla and the packs of the launcher's asset index, such as Programmer Art: the runtime inventory id and the asset index. A pack without a source, such as one a mod builds in memory, is read at each reload and published only when the hash of what it holds differs.
- **Content:** listed through the pack's own `PackResources`, so its overlays are resolved by the game.
- **Order and filters:** the Resource packs fact names each enabled pack's layer and its `filter` patterns. `ResourcePackStack` already takes a path from the highest layer that has it, reads atlases from every layer and reads a `.mcmeta` only from the layer that supplies its image or one above it; it adds the filters of the packs above.
- **Trade-off:** Companion resolves the order and filters, where the game's resource manager did. These are two rules of Minecraft's; a test in the mod compares the result with the game's own resource manager for the test instance's packs, so the game stays the reference.
- **Cost:** vanilla's layer is built once per runtime, not at every start and reload; enabling Programmer Art builds a small layer once; a save rebuilds the managed pack's layer from the files that changed.
- **Kept:** `cache/pack-layers/<key>.zip`, the layers of the current stack and, beyond them, the most recently used up to a size limit; a layer a renderer holds open is removed after it lets go, as today.

## Protocol

One envelope for state, two for reloads:

| Message | Direction | Content |
|---|---|---|
| `FACT` | Game or server to Companion | Key, revision, value or file |
| `RELOADING` | Game or server to Companion | Owner, reload id, cause |
| `SETTLED` | Game or server to Companion | Owner, reload id, the keys that changed, the layers still being built |

`FACT` replaces `PACK_STACK`, `DATAPACKS`, `PLAYING`, `SERVER_SCRIPTS` and `PREPARED_FILE`. On a new session the game sends every fact it holds once, which replaces the replay of prepared files and the pack stack sent again on every `PLAYING`. A server's facts travel inside `FROM_SERVER` as today. Each fact kind registers its codec on both sides, so a category adds facts without a new message; A4 builds its registration on this. Requests and answers stay messages: `CHANGE`, `RELOAD`, `DATAPACKS_REQUEST`; answers carry the connection number they were asked on.

## Storage

- `runtime/catalog.json` keeps the Catalog only, captured once per runtime inventory. Names and tints are written beside it by revision, so Companion restores the last ones with no game running.
- `cache/inspection-previews` goes; `cache/pack-layers` replaces it, with `fluids.json` per runtime inventory.
- [STORAGE.md](STORAGE.md) changes with it. Old files are not migrated.

## Order of work

A stack, each layer at most about 500 lines, each measured on the test instance with a timing line per fact in the logs:

1. **Companion's consumers, no protocol change.** Separate signals for resource packs, datapacks and Playing; hidden pages wait; the tree refreshes its nodes; no-op notifications go; the missing follows and the `ConfigPanel` leak are fixed. A test counts page loads: a pack toggle loads the Files and Packs tabs once and nothing else.
2. **Facts and reload steps.** `FACT`, `RELOADING`, `SETTLED`; the fact store with notifications held until `SETTLED`; the status bar; pack changes answered after `SETTLED`; answers bound to their connection. The state messages move onto `FACT`. One protocol version.
3. **The catalog split.** Catalog and Names and tints, the latter captured in the apply phase and published by revision; server configuration paths from Playing; the index lays names over ids.
4. **Pack layers.** Per-pack archives with stamps, filters in the stack, the differential test; the single archive and `ResourceSnapshots` go; the quick texture path updates the managed pack's layer.
5. **File facts.** The project's watcher for `options.txt`, configuration, `level.dat` and logs; the game's report of a loaded configuration into `ConfigChanges`.
6. **Registration**, with A4: a category registers its fact kinds, codecs and the pages that follow them.

## Decisions open

| Decision | Recommendation |
|---|---|
| One `FACT` envelope replacing the state messages, or new messages only for the new facts | One envelope: one way to publish, deduplicate and restore, and what A4 registers into |
| A reload's facts held until `SETTLED`, or shown as each arrives | Held: the screen changes once; a slow layer still comes after |
| One archive per pack, or one archive rebuilt only when its fingerprint changes | Per pack: a toggle and a start cost nothing, and a save only its pack |
| Files watched by Companion, or reported by the game | Watched: works with the game closed and catches every writer |
| Where it goes in the roadmap | Between A3 and A4, which registers facts |

## Not in this

- Live values of C2, which are streams.
- The Files tab reading packs it cannot see today, such as those of the asset index and those mods build in memory. Pack layers make it possible later, for more than four folders.

