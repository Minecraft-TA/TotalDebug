# The Project tree on the systems

The Project tree is the one part of Companion's window that the systems migration (#112 to #123, [SYSTEMS.md](SYSTEMS.md)) left on its own ways: #120 recorded it under "left as it is". This document lists every part of the tree, what each does today, what moves onto which system, what stays and why, and the finish line and tests of the PR that moves it.

Written on 2026-10-01 and revised the same day after a review by Codex. The review found three gaps:

- The plan compared a snapshot of each root's source while the rows read their owners live.
- Its reveals waited for the loader to be idle rather than for the roots of their own project.
- Its inventory of today's behaviors was incomplete.

## The parts

| Part | Does | Lines |
|---|---|---|
| `FileTreeView` | Decides which roots exist, builds them, follows changes, reveals rows for navigation, the context menu, opening a row | 548 |
| `LazyFileJTree` | The rows: loads a node's children on file work when it is expanded or refreshed, drops a load overtaken by a newer one (`revision`, `activeLoads`), keeps expansion and selection across a reload, compacts single-folder chains, reveals a path | 837 |
| `LazyTreeNode`, `TreeItem`, `DirectoryTreeItem`, `DirectoryChain`, `FileSystemDirectoryItem`, `FileSystemFileItem`, `FileTreeItemFactory` | The row model and the file rows | 438 |
| `ModTreeItems` | The Modpack root and its rows, from the catalog, the runtime's modules, the change count and whether there are logs, read live through a `Supplier` | 470 |
| `WorldTreeItems` | The World root and its rows, from the world's reading, or on a server from the datapacks it names, read live from the owners | 118 |
| `DecompiledSourcesTreeItem` | The decompiled sources root, from the decompiler's cache; follows the decompiler's `cached` signal itself | 54 |
| `RuntimeSourceTreeItem`, `ZipFileRootItem` | The Runtime root's modules, libraries, folders and archives | 530 |
| `ScriptFileActions` | Creates, duplicates, renames, moves and deletes scripts on file work, then refreshes the folders it changed and restores or reveals the result | 481 |
| `NavigationService` | Reveals the row of a navigation's target through `FileTreeView.reveal…`, after checking that its project and runtime are still current | |
| `MainWindow` | Builds the tree, and pushes into it: `reloadProfile` on a project switch and on window creation, `refreshModpack` on the catalog and the changes, `reloadProfile` again on `runtimeChanged` | |
| `CompanionApplication` | Calls `refreshProfile` on a project switch (`refreshUiProfile`) and window creation, and `runtimeChanged` when the runtime binding changes | |

## The roots

| Root | Exists when | Its rows come from | What changes them | How the tree learns of it today |
|---|---|---|---|---|
| Scripts | The scripts folder exists | Listing folders, on file work | Companion's script actions; other programs; a tool made from the Tools menu | Script actions call `refreshDirectory`; the user coming back refreshes it (`FileTreeView:122`); a folder made later goes through `ensureScriptsRoot`; a reveal of a file not found lists the loaded folders again (`:474-478`) |
| Modpack | There are runtime modules, a shown catalog, changes in effect, or logs | The shown catalog, the runtime's modules, the change count, whether there are logs | The catalog (everything below), the change record (only the root's own rows), the game writing its first log | `MainWindow` follows the catalog and the changes and calls `refreshModpack`; every `reloadProfile` checks for logs on the Swing thread |
| World | The `saves` folder exists, or the game plays on a server | `WorldReading`'s value; on a server, whether it runs TotalDebug and the datapacks `GamePacks` holds | The world's reading, the game playing another world or leaving it, the datapacks | Three subscriptions of its own with a project check by hand (`FileTreeView:289-307`) |
| Decompiled sources | A runtime binding with modules | The decompiler's cached classes | The decompiler caching a class | The row subscribes to `cached` in its constructor and loads its root, also while collapsed |
| Runtime | There are runtime modules | The runtime's sources; an archive is indexed when expanded | A runtime binding installed or closed, local sources found again | `runtimeChanged` reaches `MainWindow.refreshRuntimeSources`, which calls `reloadProfile` |

## What is wrong today

Found by reading the code at `52ddd977`. The finish-line tests confirm each point before the change.

1. **One `PLAYING` reloads the whole tree.** `playingChanged` calls `reloadProfile` (`FileTreeView:294-299`), which builds every root anew and calls `refreshRootNodes`, that is `updateChildren(root, roots, true)` (`LazyFileJTree:548-550`). With `true`, every loaded root and every row loaded below it loads again (`LazyFileJTree:605`). An expanded archive is indexed again, as `RuntimeSourceTreeItem` makes a new `ZipFileRootItem` per load (`RuntimeSourceTreeItem:128`).
2. **The World rows are asked to load several times for one `PLAYING`:**
   - the reload of all roots;
   - `refreshRoot(WORLD)` right after it, which bumps the node's revision while the first load runs, so that load is dropped and run again (`LazyFileJTree:342`);
   - the datapacks signal, which `GamePacks` fires on every `playing` change (`GamePacks:60-70`) and again when a server answers;
   - `WorldReading`, which follows `playing` and the datapacks too (`WorldReading:41-43`), firing `changed` after it read.
3. **File access on the Swing thread.**
   - Every `reloadProfile` checks the scripts and `saves` folders and calls `GameLogs.any`, which looks for two logs and may open `crash-reports` (`FileTreeView:252-260`).
   - `refreshModpack` calls `GameLogs.any` on every catalog and change-record signal (`:323`).
   - `FileSystemDirectoryItem`'s constructor checks its folder.
   - `findJrtModule` lists the JDK's modules when revealing a JDK class (`:525`).
4. **Subscriptions of its own:**
   - the World root's three, each checking the project by hand (`:289-307`), the pattern `CurrentProject.follows` replaced elsewhere;
   - the user coming back (`:122`).
5. **A newest-wins of its own** in `ensureScriptsRoot` (`pendingScriptsProject`, `pendingScriptsRoot` and the `RETIRED` checks), beside `PageLoader`'s.
6. **Pushes from outside:** `MainWindow`'s `changesRecorded`, the tree's part of `catalogChanged`, `refreshRuntimeSources` and `refreshProfile`, and `CompanionApplication.refreshUiProfile`. Opening the window builds the roots twice (`MainWindow:242` and `CompanionApplication:1093`).
7. **Nothing tells the tree of a first log.** Whether there are logs is checked only when something else rebuilds the roots, so the Logs row can appear late.

## The design

### Sources: what a root is built from

The read takes, for each root, a **source**: an immutable value of what its rows show. The root's item is built from its source and keeps it. Its rows, including rows loaded later when the user expands them, are built from that source, never from a live owner. A newer source replaces the item. So the source a read compares is always the one the rows came from.

| Root | Its source | When it differs |
|---|---|---|
| Scripts | Whether the folder exists | The root appears or goes. Its rows are folder listings, refreshed by script actions and on the user's return. |
| Modpack | The shown `CatalogIndex` and the runtime's sources, compared by identity; the change count; whether there are logs; the catalog's status, for the root's label | The index or the sources: the root and every row loaded below it load again. The count or the logs: the root's own rows. The status alone: the root's row is drawn again, nothing loads. |
| World | Locally: the world's folder, how many game rules and datapacks it has. On a server: the `playing` value, which says whether it runs TotalDebug, and how many datapacks it named | The root's rows load again. A source of the other kind replaces it. |
| Decompiled sources | The decompiler of the runtime binding, by identity | The root is replaced |
| Runtime | The runtime's sources, by identity, and whether they are the game's or local | The root and every row loaded below it load again |

The catalog's shown index is compared rather than its state. `PackCatalogService` keeps the shown index while it captures again (`PackCatalogService:102-111`), so capturing reloads nothing, and every capture that finishes is a new index, which reloads Mods also when only a pack's files changed. The World source holds the counts its rows show, not the whole `WorldReading.World`, whose time, weather and icon change the rows not at all.

**A row keeps its item while its source is the same.** `TreeItem` may name its source. A reload that finds a row with an equal source keeps its node and its item, so a load under way below it goes on. A count-only Modpack update keeps the Mods row and its loads.

**Files that change at the same path.** Runtime rows and mod resource counts come from files. Two triggers cover them:

- a new runtime binding;
- the local sources' guard (`localGuard().onInvalidated`), which finds the sources again and makes a new `RuntimeSourceCatalog`.

While the game runs, its archives are fixed. Today a `PLAYING` also happens to refresh them; that goes. A rescan that found the same sources still makes a new catalog and reloads Runtime, which is rare enough to accept.

### One loader for the roots

The tree reads its roots through one `PageLoader` with the tree as its page:

- **The first read is when the tree is first shown.** No read happens in the constructor or because the window was built.
- **Follows:**
  - `CurrentProject.changed()`;
  - the current project's catalog, change record, world reading, `playing` and datapacks;
  - the user coming back (`WindowFocus.returned()`).
- **The read:**
  - prepared on the Swing thread, where it takes the current project, its runtime binding, and the owners' published values that never block (the catalog's state, the change count, `playing`, the server's datapacks);
  - run on file work, where it checks the scripts folder, `saves` and the logs, and takes the world's value (`WorldReading.value()` may block until its first read, so it is never called on the Swing thread);
  - returns `Roots`: the project, the runtime binding, and each root's source or its absence.
- **The show, on the Swing thread, with no disk access:**
  - Roots of another project than the one shown replace every root.
  - Otherwise, a root that appears is built and inserted at its fixed place, and a root that goes is removed.
  - A root whose source differs is handled as the sources table says.
  - A root whose source is the same keeps its node and item.
  - Only the items inserted or replaced are built, so a dropped read leaves nothing to dispose.
  - The user coming back (asked through `fired`) also lists the loaded Scripts folders again.

**What changes when a signal fires:** the signals only say when to read. What loads is decided once per read, from the sources:

- A `PLAYING` that leaves the world's counts as they were loads no row.
- The world's reading publishing another world loads the World rows once.

This is the comparison the resource editor's follow already makes, `record.change(target)` against what it saw, applied per root.

### Reveals

A reveal goes to the roots of the project and runtime binding it was asked for, and only to those:

- **Wait for the right roots.** `FileTreeView.reveal…` takes the project and binding of the navigation that asked. If the shown roots are of that project and binding, the reveal goes ahead. Otherwise it asks the loader for its next read (`PageLoader.next()`, below) and checks again.
- **Fail when they can never come.** When that project or binding is no longer current, the reveal fails with a `CancellationException`, as `NavigationService` already treats a navigation overtaken by a switch.
- **A failed read fails the reveal.** When the roots read fails, the reveal fails with that failure, never succeeding into the roots shown before.

This holds whatever order signals and navigations arrive in: a reveal checks what is shown, not whether a read is under way. A reveal asked before the tree was first shown, such as one queued before the window opens (`CompanionApplication:1105`, which does not wait for its navigations), waits until the tree is shown and has read.

A reveal of a script not found under a shown Scripts root lists the loaded Scripts folders again once and tries again, as `revealLocalPath` does today. A tool the Tools menu makes is navigated to without the tree being told (`ToolsMenu:90`), and Show in Project then finds it this way. `refreshDirectory` under a Scripts root not shown yet asks for the next read, which finds the folder and inserts the root. This replaces `ensureScriptsRoot` and its pending fields: script actions during one read share the next one.

### `LazyFileJTree`

- `refreshRootNodes` and its reload of everything loaded give way to `updateRoots(roots, reloads)`. It keeps the nodes and items of roots whose source is the same, replaces the others, and loads again only the roots `reloads` names, each with `ROWS` or `BELOW`.
- A `BELOW` load under way is not narrowed by a later `ROWS` (as `LazyFileJTree:793-798` does today). An unloaded root stays unloaded.
- A root inserted or removed above the visible rows keeps the top visible row in place.
- `refreshRoot(String)`, `refreshRoot(item, below)` and `insertRootNode` go.
- The per-node loading stays: `revision`, `activeLoads`, the disposal of dropped results, a descendant's failure kept from its parent, and the restoration of expanded and selected rows, which gives way to the user's next action. It is the tree's own loader of its rows, which load as they are expanded, not as the page is shown.
- A test-visible count of loads per node, as `PageLoader.reads()`, lets tests count.

### The decompiled sources row

The row keeps its subscription to its decompiler's `cached` signal, recorded in SYSTEMS.md as an exception:

- **Why a loader cannot follow it:** the decompiler belongs to one runtime binding, and no signal says when the binding changes (D2). The row is built for one binding and replaced with it.
- **Lifetime:** it subscribes when the show builds it for insertion or replacement, and lets go when it is replaced or removed. A dropped read builds none.
- **What changes:** on a fire it loads its root again only if the root is loaded. Today it also loads a collapsed root in the background.

### `runtimeChanged`

`MainWindow.runtimeChanged` asks the tree's loader to read, in place of `refreshRuntimeSources`. The runtime binding has no owner signal. Giving it one is its own change, because the status bar, the editor's analysis, navigation and the actions follow it too; it belongs with the split of `CompanionApplication` that A4 brings. The reveals do not depend on this call's timing, since they check the binding of the shown roots.

### What is deleted

From `FileTreeView`:

- `reloadProfile`, `refreshModpack`, `ensureScriptsRoot`, `hasScriptsRoot`;
- `pendingScriptsProject`, `pendingScriptsRoot`, `removeWorldListener`, `stopFollowingFocus`;
- `displayedProject`, `disposed` and the `Supplier<ProjectScope>` it is built with. The shown `Roots`, the loader's disposal and the `CurrentProject` take their places.

From `MainWindow`:

- `changesRecorded`, and its follow;
- the tree's call in `catalogChanged`, which keeps refreshing the editor tabs' identities and Search Everywhere;
- `refreshRuntimeSources`;
- the tree's part of `refreshProfile`.

### What stays

- **`ScriptFileActions`** refreshes the folders it changed and restores selection and expansion: the outcome of its own action, which goes to whoever started it (section 1).
- **The busy gating** of script actions, the relocation of open scripts, history and breakpoints, the creation parent, the duplication of unsaved drafts, the refusal for running scripts and breakpoint scripts, and deleting to the recycle bin.

## New in the systems

Both are recorded in SYSTEMS.md with this PR.

**`PageLoader.next()`** (section 3) asks for a read and returns a future of the result shown by a read that started after the call. Its contract, each point tested:

- **A request during a read:** the running read's result is dropped, as today, and the future waits for the next read.
- **A hidden or held page:** the future waits until the page is shown and released and has read.
- **A read the page cancels**, as `hold` does: the future waits for the read after release.
- **A failed read:** the future fails with that failure.
- **A `prepare` that returns null** (nothing to read): the future completes with no value.
- **`show` asking for another read:** the future completes with the result it was waiting for, and the new request does not delay it.
- **Disposal:** the future fails with a `CancellationException`.

**`PageLoader.follows(CurrentProject, Function<ProjectScope, Signal>)`** (sections 1 and 3) follows the named signal of whichever project is current. It is built on `CurrentProject.follows` and keeps its handle, which the loader's disposal removes. It hands on to the loader in the Swing step `CurrentProject.follows` already uses, with no second hop. A fire from a project no longer current is not told, as `follows` already ensures.

SYSTEMS.md section 3 also records the tree: its rows load per node as they are expanded, its roots are compared by source, and the decompiled sources row keeps its subscription (D4).

## Decisions

| | Decision | Recommendation |
|---|---|---|
| D1 | How the roots load | One loader for all roots, each root reloaded by comparing the source its rows were built from. A loader per root could also work; one loader gives one value to compare a reveal's project and binding with. |
| D2 | The runtime binding | `runtimeChanged` stays a call that asks the tree to read; a signal for the binding comes with A4. The reveals do not depend on either. |
| D3 | When the tree first reads | When it is first shown, as every page. Reveals asked earlier wait. |
| D4 | The decompiled sources row | Keeps its subscription to its own decompiler, recorded as an exception, until the binding has a signal (D2); a collapsed root no longer loads. |
| D5 | A project retired without a switch | Not a case: `retire` is followed by `makeCurrent` in the same switch (`CompanionApplication:700-718`). The test for it is replaced by one of the real switch, which publishes no project between the two. |
| D6 | The Logs row | Appears, or goes, when the user comes back after the game wrote its first log or the logs were deleted. The tree is not told while the user stays in Companion. |
| D7 | An architecture rule for subscriptions | `SystemsRulesTest` counts calls to `Signal.subscribe` in `ui/` per file, with how many each file may make and why, as its other rules do. Subscriptions to notifications and script runs, which are events, are not counted. |

## Finish line

Each is a test along the user's path, unless it says otherwise:

- The window is built as the application builds it and shown offscreen (`UiTestScope.show`).
- The starting state is stated per test.
- Loads are counted per node from the action until the tree is settled.
- The user coming back is told through `WindowFocus.returned()`.

**New behavior.** These are expected to fail on today's code; each is run there first to confirm.

1. **Singleplayer world.** The Scripts, Mods, World and one Runtime archive rows are expanded. Joining another world loads the World rows once, after the world's reading published it. No other node loads, and the archive is not indexed again. Joining the same world again loads nothing.
2. **Server.** Joining one adds the World root. Its rows load once when the server named its datapacks.
3. **The user coming back** reads the roots once and lists the loaded Scripts folders again. A Logs row appears after a first log, as a load of the Modpack root's own rows, and goes when the logs were deleted. Nothing else loads.
4. **A count-only update during a load.** A change recorded while the Mods row loads lets that load finish and does not start it again.
5. **An unrelated update during a load.** A roots update while a Runtime archive loads lets that load finish.
6. **A failed roots read.** A reveal asked then fails with the read's failure.

**Kept behavior.** These pass on today's code and must keep passing.

7. **A change recorded** loads the Modpack root's own rows once and nothing below. The first change makes Modpack appear and the last one, without a catalog, makes it go.
8. **A catalog captured** loads the Modpack root and every row loaded below once, and refreshes the editor tabs' identities and Search Everywhere. Capturing again while a catalog is shown loads nothing.
9. **A runtime binding installed, closed, or local sources found again** replaces the Runtime and decompiled sources roots, with the label Runtime or Sources. A navigation queued for the new binding reveals its row. A local archive replaced at the same path shows its new entries.
10. **A project switch** shows only the new project's roots. A reveal asked for the old project fails as cancelled. A roots read for the old project, held before it runs, is not shown.
11. **Scripts.** The first script created from the tree makes the Scripts root and is revealed. A tool made from the Tools menu into an already loaded `tools` folder is found by Show in Project.
12. **Opening the window** reads the roots once, when the tree is first shown. A navigation queued before reveals after it.
13. **The Swing thread stays free.** While a roots read is held, the Swing thread answers and the tree is unchanged.
14. **Show in Project for every kind of target:**
    - a mod, other namespaces, single-kind content, configuration, resources, logs, changes and key bindings;
    - the World tabs, and the fallback to the World root for a tab it has no row for;
    - a library, a module with several sources, and a JDK class;
    - a local file, an archive entry and a script folder.

    Each selects, expands, scrolls to and focuses its row.

**How reads are held.**

- **A read held before it runs:** fill the file workers with blocked tasks, wait until all of them started, and release them in `finally`.
- **A load held while it runs:** use a latched row source, as `RootRefreshTest` and `FileTreeRootPreparationTest` do.
- No production hook is added for a test.

## Tests that change

| Test | Change |
|---|---|
| `FileTreeRootPreparationTest` | Becomes the loader's cases: refreshes during one read share the next one; a switch during a held read shows only the new project's roots; disposal drops the read. The `retire` case becomes the real switch (D5). |
| `FileTreeRefreshTest` | Builds the tree with a `CurrentProject`, shows it, and waits for `next()` instead of calling `reloadProfile` |
| `RootRefreshTest` | Tests `updateRoots` with `ROWS` and `BELOW`, `BELOW` under way not narrowed by `ROWS`, and an unloaded root left unloaded |
| `LazyFileJTreeTest` | Ported from `refreshRootNodes` to `updateRoots`, keeping its cases: loaded folders kept, expansion kept, a selection no longer present removed |
| `LocalModSourcesTest` | Shows the tree and waits for the roots |
| `ScriptFileActionsTest`, `NavigationOperationTest`, `ProjectSwitchLifecycleTest`, `FileTreeViewMenuTest` | Build the tree with a `CurrentProject`. Reveals take a project and binding. |
| `PageLoaderTest` | Gains `next()`, each point of its contract, and the project follow |
| `SystemsRulesTest` | Gains the subscription rule (D7) |

## One PR, its commits

The risk is in the reveals (`next()` and the project and binding they check) and in keeping rows whose source is the same. The rest repeats proven patterns. The PR has four commits, each of which compiles and passes:

1. `PageLoader.next()` and the project follow, with their tests and SYSTEMS.md.
2. The kept-behavior tests (7 to 14), passing on the old tree.
3. The move:
   - `LazyFileJTree.updateRoots` and row sources;
   - the root items built from their sources;
   - `FileTreeView` on its loader, with reveals by project and binding;
   - `findJrtModule` on file work;
   - `MainWindow` and `CompanionApplication` without their pushes;
   - the tests that change, and the new-behavior tests (1 to 6). While developing, these run red against the old tree first.
4. The subscription rule (D7).

## Not in this

- **The runtime binding as state with a signal**, and the other `CompanionUi` calls: `refreshProfile` for the status bar and the actions, `runtimeChanged` for the editor and navigation. They come with the split of `CompanionApplication` at A4.
- **Restructuring `LazyFileJTree`** beyond `updateRoots` and row sources.
- **`makeCurrent` firing the current project's signal while holding `lifecycleLock`.** This is against section 1. Its followers (`CurrentProject.follows`) take their own lock and subscribe and unsubscribe under it, without calling back into the application, so no lock order is inverted today. Moving the fire out of `lifecycleLock` changes the order of the switch, and is its own change.
