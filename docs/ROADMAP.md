# Roadmap

Agreed order of work from 2026-09-28. [VISION.md](../VISION.md) says where TotalDebug is heading; this document says what comes next, what blocks what, and what can run at the same time. When they disagree about order, this document wins. Update it when an item lands or a decision changes.

## How work runs

- **One item is one PR**, or one stack when it is too large to review at once. An item is done when its "Done when" holds on the test instance.
- **At most two items at once:** one from the critical path and one from the side lane. The side lane takes items that touch different code, so the two PRs do not conflict.
- **Items that change the protocol run one at a time.** Each bumps the protocol version and edits both applications.
- **A category or feature is agreed before it is built.** The design goes into its doc first, as for [MODPACK.md](MODPACK.md) and [RESOURCE_EDITING.md](RESOURCE_EDITING.md).
- **Experiment branches are idea sources**, not code to merge: `claude/world-inspection`, `codex/world-inspector-prototype`, `codex/runtime-class-patching` and `codex/programmable-debug-objects`.

## In flight

Nothing. Parked, from 2026-09-28, before A2 to A4, conflicting with `1.21.1` and to be rebuilt on it rather than rebased:

| PR | Item |
|---|---|
| [#75](https://github.com/Minecraft-TA/TotalDebug/pull/75) | Game rules, live or in `level.dat` |
| [#76](https://github.com/Minecraft-TA/TotalDebug/pull/76) | Mixins row |

Game options (B2) and the README collage of the new features are paused until asked for again.

## Critical path

Two chains carry most later work:

```text
A1 Game location ─► A2 Mod sides and relay ─► A3 Change pipeline ─► Systems ─► A4 Category registration
C0 Module decisions ─► C1 Modules ─► C2 Live channels ─► C3 Companion extension points
```

C2 also needs A2, and C3 also needs A4. Creation (E) and reach (F) build on both chains.

A comes first because every new write category and direct server access build on it; pack order (#74) and game rules (#75) already added one more place each that decides on its own whether the game is there.

## Items

### A. Foundations: where the game is, and one way to change it

Today each write category decides for itself whether the game runs, is connected, or has the world open (`ConfigChanges`, `KeyBindingControl`, `ResourceEdits`, `PackSelections`, game rules), and the mod's client code reaches into the integrated server (`ResourceReloads`, `PackStackPublisher`, `GameRuleControl`). Where code runs is named by three separate client/server types and a `serverSide` flag passed between the script services.

| Item | Content | Needs | Done when |
|---|---|---|---|
| **A1 Game location** (done: #77, design in `docs/GAME_LOCATION.md`, follow-ups in #78) | One published state in Companion: the pack on disk; the client (absent, running unconnected, connected); the server (none, integrated, remote; direct later) and how it is reached. One `Side` type in the protocol replaces the three types and the flag. | #75 merged | Every write category reads this state; no category checks `GameLock`, `session.lock` or the connection itself. The tests are a table of states. |
| **A2 Mod sides and relay** (designed in `docs/MOD_SIDES.md`; layer 1 merged as #79; `/decompile` and its plumbing removed in #80; layer 2, the relay, merged as #81; the server class handshake replaced by a per-run link check, merged as #84; layer 3, the world's datapacks and data reload as server operations, merged as #94 and #95; layer 4, remote servers, decided as proposed and merged as #99 and #100; A2 is done but for game rules, #75) | Split the mod into common, client and server parts. One relay carries messages addressed to the server through the client, both ways, and replaces the per-feature payloads. Datapack reload, the datapack stack and game rules move to the server part, with an operator check like `ServerScriptPolicy`. | A1 | No client class calls `getSingleplayerServer()`. Datapack reload and game rules work on a remote server for an operator. |
| **A3 Change pipeline** (designed in `docs/CHANGE_PIPELINE.md`; layer 1, the pipeline with key bindings, merged as #90; layer 2, resources, merged as #91; layer 3, a reload queue per owner, merged as #92; layer 4, pack order, merged as #97 and #98; layer 5, configuration, merged as #101; layer 6, the Changes page through the categories' labels, merged as #102; A3 is done) | One path for a change: the side that owns it, live apply, offline write, change record, revert, conflict check. Configuration, key bindings, resources, textures, pack order and game rules move onto it. When it cannot run, it names the exact requirement. | A1; A2 for server-owned changes | Each category keeps only its own reading and writing of values. |
| **Reload updates** (designed in `docs/RELOAD_UPDATES.md`; steps 1, 2 and 5 merged as #105 to #108; step 3 deferred; step 4, the icon archive, is #111, its remaining cost #110) | Each page follows only what it shows and waits while hidden; the game sends only what a reload changed, after it ended; the catalog splits into what a game run fixes and names and tints; the icon archive is rebuilt only when what it holds differs; `options.txt` is watched for key assignments. | A3 | Enabling a resource pack without language files updates the Packs and Files tabs and nothing else; a reload that changed nothing redraws nothing. |
| **Systems** (designed in `docs/SYSTEMS.md`, 2026-09-30; the migration merged as #112 to #123, its cleanup as #125 to #133 and in A4; done, with the exceptions SYSTEMS.md keeps) | The few systems every feature uses: owners with signals, one file watcher, one page loader, one set of workers, the pipeline's write queue, messages registered by their owners; rules in AGENTS.md checked by an architecture test. Features wait until it is done. | A3, reload updates | The architecture test lists no exception the design does not name; no page reads twice or while hidden. |
| **A4 Category registration** (designed in `docs/A4_CATEGORIES.md`; merged as #134 to #138 on 2026-10-05; the registry from outside Companion moved to C3 by the user's decision; A4 is done) | A category registers its protocol handlers on both sides, its project service and its Modpack rows. The built-in form of [Modpack rows as an extension point](MODPACK.md#modpack-rows-as-an-extension-point). `ui/components/catalog` splits into one package per category. | Systems | Each category is one package with its own `Page`. Adding one without editing `CompanionApplication`, `CompanionAppClient` or `ProjectScope` is C3's finish line now. |

### B. Modpack content

| Item | Content | Needs | Done when |
|---|---|---|---|
Each category is agreed in [MODPACK.md](MODPACK.md) before it is built, and polished fully before the next starts.

| Item | Content | Needs | Done when |
|---|---|---|---|
| **B1 Recipes and tags** | Capture recipes and tags from the running game with the pack catalog. Definition pages show how a thing is made, what uses it and its tags, instead of data files found by name. Tags come back with recipes, which use them as ingredients. | Nothing | An item page answers "how is it made" and "what uses it" from the game's own recipes. |
| **B2 Game options** | Read-only page first: options and key conflicts. Writing `options.txt` comes after A3. | A3 for writes | Options are listed with their current values. |
| **B3 Event listeners** | Which mods listen to which events, in which order, next to Mixins as program insight. | Nothing | |
| **B4 Biomes** | The pack's biomes with their features, spawns and owning mod; tags from B1. | B1 | |
| **B5 Villager professions** | Professions, their workstations and trades. | B1 | |
| **B6 Overview with update differences** | The pack overview, with what changed between two runtime inventories. | Nothing | |

### C. Scripting becomes modules

The design is [EXTENSIBILITY.md](EXTENSIBILITY.md#migration-order). Today a tool is a script with an `// inspect:` line.

| Item | Content | Needs | Done when |
|---|---|---|---|
| **C0 Module decisions** | Settle the [open decisions](EXTENSIBILITY.md#open-decisions): distribution, channels, bundled modules, trust. Read `SCRIPTING_FUTURE_PLAN.md` and `SCRIPTING_ASSESSMENT.md` in the creation prototype's worktree as reference. | Nothing | EXTENSIBILITY.md has no open decision that C1 or C2 depends on. |
| **C1 Modules** | Folders, manifests and library dependencies. The built-in readers move into a bundled module, replacing the reader snippet and `// inspect:`. | C0 | The bundled readers run as a module. |
| **C2 Live channels** | The installed lifecycle in the game: owned context, channels and streams. Live refresh is pushed instead of polled. Server placement uses A2. | C1, A2 | A reader streams a value to Companion and stops cleanly when replaced. |
| **C3 Companion extension points** | Fact presenters, declarative panels, then Swing windows; Modpack rows from modules. | C2, A4 | The AE2 example in EXTENSIBILITY.md can be built as a module. |
| **C4 Rendering extension points** | The Fusion and OBJ model loaders move into modules; render capture in the game. | C3 | Later. |

### D. Workspace

The design is [VISION.md, section 8](../VISION.md#8-a-workbench-that-keeps-its-arrangement).

| Item | Content | Needs | Done when |
|---|---|---|---|
| **D1 Session restore** | Per project: open tabs, their order, what each page showed, and a waiting state for a subject that cannot be read yet. Unsaved script edits survive a crash. | Nothing | Restarting Companion or switching projects returns to the same tabs. |
| **D2 Pinned tabs** | A pinned tab stays; navigation opens beside it. | D1 | |
| **D3 Pinned facts** | Pin single facts into one watch board that updates live and links back to its subject. | D1, C2 | |
| **D4 Detached windows** | Any tab moves into its own window and back; positions are restored. | D1 | |
| **D5 Docking and layouts** | Tool views dock to the edges; editors split; named layouts per kind of work. | D4 | |

### E. Creation: programmable items and blocks

Creation is built anew on the current baseline. The September prototype is outdated and its code is not carried over; it is a reference only. It lives in the Codex worktree `.codex/worktrees/80e5` on `codex/programmable-debug-objects`, with uncommitted design documents such as `CREATION_VISION.md`, `CREATION_BACKLOG.md` (work packages W1 to W15) and `CREATION_DESIGN_NOTES.md`.

| Item | Content | Needs | Done when |
|---|---|---|---|
| **E1 Creation design** | A new design on the current baseline: definitions, ownership, client and server placement (A2), modules (C1). The prototype's documents are read for ideas and lessons, not copied. | C0 | Agreed design doc. |
| **E2 Programmable items** | Authored behavior and assets on a usable item, with F6 leading back to its definition. | E1, C2 | |
| **E3 Programmable blocks and block entities** | Issue [#23](https://github.com/Minecraft-TA/TotalDebug/issues/23). | E2 | |
| **E4 Runtime class patching** | Port from `codex/runtime-class-patching` with its own design. | C1; own design | |

### F. Reach

| Item | Content | Needs |
|---|---|---|
| **F1 World data editing** | Blocks, entities and stacks edited from the subject page, as in [VISION.md, section 5](../VISION.md#edit-what-the-subject-page-shows). Its own design first. | A2, A3 |
| **F2 Direct server access** | A dedicated server opens its own Companion connection; the server part from A2 serves it unchanged. Authentication over a network needs its own design. Compiling for a dedicated server needs the server's own classes, which the creation prototype found missing. Candidate: an SCNet codec API so the relay skips the body copy. | A2, C2 |
| **F3 The game as a second view** | Overlays of pinned facts, highlighting from Companion, drawing from scripts. | C2, D3 |
| **F4 Insight** | Searching the world, performance by subject (replaces [#18](https://github.com/Minecraft-TA/TotalDebug/issues/18)), recording over time, pack health (needs B1), saves offline. | C2, B1 |

Later, as in VISION.md: the living encyclopedia, connected setups and simulation, agents that build, the embedded assistant.

## Possibilities

Not planned yet; each names the item it would join. They build on the server's link check (#84, see [MOD_SIDES.md](MOD_SIDES.md#server-scripts)), which answers whether a script links on a server without running it or changing anything.

| Possibility | Content | Would join |
|---|---|---|
| **Check without running** | A "check against the server" action, and checking every saved script of a project after a modpack update, listing what no longer links. | B6, as part of what an update changes |
| **Link check when installing creations** | Code installed into the world runs later, when a player triggers it. Its references are checked when it is installed, so it cannot fail on first use hours later. | E1, as part of the design |
| **Marks in the editor** | The check names each member that does not link; Companion maps those to their places in the source and marks them in the editor rather than only in the run's result. | C2 or D, with the editor's diagnostics |

The change pipeline (A3, see [CHANGE_PIPELINE.md](CHANGE_PIPELINE.md)) passes every change through one place, which opens:

| Possibility | Content | Would join |
|---|---|---|
| **Saved versions** | Every saved value kept, so a change goes back to any earlier save, not only to the original: variants tried in the game, and a series of changes an agent made, reviewed and taken back step by step. [Details](CHANGE_PIPELINE.md#later-saved-versions). | F or the agents of the vision, when changes are made in series |

## Side lane: problems to fix

These touch little shared code and pair with any critical-path item.

| Item | Content |
|---|---|
| **M1 Decompiled classes miss runtime changes** | A decompiled Minecraft class can show the class file on disk rather than what the game runs: NeoForge's patches, coremods, access transformers and Mixins can be missing. [USAGE.md](USAGE.md#source-navigation) names the limit. First reproduce with a concrete class and find which change is missing; then decide between reading the transformed bytes from the running game and marking where the view differs. The Mixins row (#76) already shows which members mods change. |
| **M2 Test suite** | [TEST_AUDIT.md](TEST_AUDIT.md): stop tests from showing windows on the desktop, give the index tests a small class corpus, remove the 12-second sidecar wait, split test tasks by requirement. |
| **M3 Review follow-ups** | What remains of [#56](https://github.com/Minecraft-TA/TotalDebug/issues/56) and [#58](https://github.com/Minecraft-TA/TotalDebug/issues/58). Items that A3 removes are closed there instead. |
| **M4 UI guide differences** | The places [UI_GUIDE.md](UI_GUIDE.md) lists as still differing, for example secondary text drawn in the disabled colour. Fixed when the code is touched, or as one small PR. |
| **M5 Old issues** | [#18](https://github.com/Minecraft-TA/TotalDebug/issues/18) and [#19](https://github.com/Minecraft-TA/TotalDebug/issues/19) are covered by F4 and by modules (C); close them with links. [#23](https://github.com/Minecraft-TA/TotalDebug/issues/23) stays open for E3. |

## What can run together

| Critical path | Side lane | Why they do not conflict |
|---|---|---|
| A1 | B1 Recipes and tags | A1 changes how writes decide; B1 adds read-only capture and pages |
| A2 | D1 Session restore | A2 is the mod and protocol; D1 is Companion's tabs and project state |
| A3 | M1 or M2 | M1 is the index and decompiler; M2 is tests |
| A4 | D2 Pinned tabs | A4 moves category packages; D2 is the tab strip |
| C1 | B2 Game options | B2 writes through the finished pipeline |
| C2 | B3 to B6, one at a time | Read-only categories do not touch the module runtime |
| C3 | D4 Detached windows | Only after C3's panel API is fixed, since both place Swing windows |

Do not pair:

- two protocol changes;
- A2 with C2, which both reshape the mod's server part;
- any A item with a category that writes, before A3;
- C3 with D5, which both own the window layout.

## Decided

On 2026-09-28:

- The Modpack categories follow the B order above; the order itself was left to this roadmap.
- Tags come back together with recipes (B1).
- Creation is built anew; the September prototype is a reference only.
- This roadmap and decisions about it are committed directly, without a PR.

## Decisions open

| Decision | Blocks | Recommendation |
|---|---|---|
| EXTENSIBILITY.md open decisions | C0 | Settle after A1, before C1 starts |
| Whether a mirrored game UI in Companion joins VISION.md | Nothing yet | Record it as an idea under section 9 |
