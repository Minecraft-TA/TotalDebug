# The Project tree on the systems

The Project tree is the one part of Companion's window that the systems migration (#112 to #123, [SYSTEMS.md](SYSTEMS.md)) left on its own ways: #120 recorded it under "left as it is". This document lists every part of the tree, what each does today, what moves onto which system, what stays and why, and the finish line and tests of the PR that moves it.

Written on 2026-10-01 and rewritten on 2026-10-02, then revised after a review by Codex of the rewrite, which found no serious problem. The first version moved the roots onto a `PageLoader` read off the Swing thread. Three reviews by Codex then found case after case in what that needed: reveals waiting for a fresh roots read, cancelling them while a hidden tree read nothing, restoring rows against roots that changed meanwhile. Decided with the user on 2026-10-02: the roots read no file at all. They are computed on the Swing thread from what owners already published, and the three facts that need the disk come from one small reading. A reveal then finds the roots up to date in the step it runs, as it does today.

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

### The roots are computed, not read

The tree reads no file to decide its roots. Everything it needs is a value an owner has already published:

| Fact | Owner |
|---|---|
| The current project | `CurrentProject` |
| The catalog's state and the runtime's sources | `PackCatalogService`, the project scope |
| The change count | `ChangeRecord.count()`, a published count that takes no lock (new): `size()` takes the record's lock, which a change holds while it schedules its save, and the writer's flush can hold that (`ChangeRecord:222-236`, `:286`, `JsonStateWriter:22-39`) |
| What the game plays, and the server's datapacks | `GameLocation`, `GamePacks` |
| The current world | `WorldReading.published()`, a new accessor that never blocks; nothing before its first read |
| Whether the scripts folder and `saves` exist, and whether there are logs | `InstanceFolders` (new, below) |
| The runtime binding | The project scope |

`FileTreeView.syncRoots()` computes the roots from these on the Swing thread, with no disk access, and hands them to `LazyFileJTree.updateRoots`. It is cheap and has no state of its own beyond the roots it shows, so it runs whenever something may have changed, and a call that finds nothing different changes nothing.

### `InstanceFolders`

A `FileReading` of the project scope, whose value is three facts: whether the scripts folder exists, whether `saves` exists, and whether there are logs or crash reports (`GameLogs.any`). Its reader runs on its strand, as every reading's.

- **When it reads:**
  - when the project opens;
  - when the user comes back, as every reading does;
  - when the game connects or plays another world, since the game makes `saves` and writes its logs;
  - after Companion made or removed the scripts folder.
- **Companion's own scripts folder.** `ScriptFiles.create` makes the folder (`ScriptFiles:100`). When it made it, it asks the reading to read again and waits for that read before it returns. `ScriptFiles.create` runs on file work and the reading on the owners' threads, which are separate pools (`Workers:19`, `:58`), so the wait blocks neither a Swing step nor the reading.
- **`FileReading.refresh()` returns a future** of the read it asked for:
  - it completes with the value once that read published it or found it unchanged;
  - a read overtaken by a newer request passes its waiters on to the read that replaces it;
  - a failed read fails them;
  - closing the reading cancels them.

  The check against closing and newer requests and the publication happen under the reading's lock in one step. The signal fires and the futures complete after the lock is released.
- **Its signal** fires as every reading's does (section 1).

### What the tree follows

- **The current project's signals**, through `CurrentProject.follows`, as the window follows the catalog: the catalog, the change record, the world, `playing`, the datapacks and `InstanceFolders`. Each calls `syncRoots()`.
- **The current project itself**, through `CurrentProject.changed()`, which calls `syncRoots()` too. Roots of another project replace every root.
- **`runtimeChanged`.** `MainWindow.runtimeChanged` calls `syncRoots()` in place of `refreshRuntimeSources`. The runtime binding has no owner signal; giving it one belongs with the split of `CompanionApplication` in step 6.
- **The user coming back** lists the loaded Scripts folders again, through `PageLoader.redraws(tree).updates(WindowFocus.returned(), …)`, as before but on the loader.

### Sources: what decides a reload

Each root is built from a **source**, an immutable value of what its rows show. The root's item keeps it, and its rows, also those loaded later when the user expands them, are built from it, never from a live owner. A newer source replaces the item.

| Root | Its source | When it differs |
|---|---|---|
| Scripts | Whether the folder exists | The root appears or goes. Its rows are folder listings, refreshed by script actions and on the user's return. |
| Modpack | The shown `CatalogIndex` and the runtime's sources, by identity; the change count; whether there are logs | The index or the sources: the root and every row loaded below it load again. The count or the logs: the root's own rows. |
| World | What its rows show: how many game rules and datapacks the world has, or on a server how many datapacks it named, and whether it runs TotalDebug | The root's rows load again. Another world with the same counts loads nothing, since its rows look the same and open the current World tab. |
| Decompiled sources | The decompiler of the runtime binding, by identity | The root is replaced |
| Runtime | The runtime's sources, by identity, and whether they are the game's or local | The root and every row loaded below it load again |

- **Signals only say when to compute.** What loads is decided from the sources. A `PLAYING` that leaves the counts the World rows show as they were loads no row.
- **Why the catalog's index and not its state.** The packs and the catalog fire when they may have changed, also with their values equal (section 1). `PackCatalogService` keeps the shown index while it captures again (`PackCatalogService:102-111`), so capturing reloads nothing, and every capture that finishes is a new index.
- **The Modpack root's label is not part of its source.** The catalog's status is drawn on the root's row from the published state each time the roots are computed, on the item the root keeps. A catalog that fails or becomes stale has no shown index any more (`PackCatalogService:41`, `:189`), so its source changes and its rows load again below, which removes the rows the catalog gave and shows Mods from the runtime's modules.
- **A row keeps its item while its source is the same.** `TreeItem` may name its source. A reload that finds a row with an equal source keeps its node and its item, so a load under way below it goes on.
- **Files that change at the same path.** Runtime rows and mod resource counts come from files. The tree reloads them when its sources say so: a new runtime binding, or local sources found again after the local sources' guard found a changed archive. The guard is checked when the runtime index or a class lookup uses it (`LocalSourceGuard:56-70`), not by itself. The tree promises nothing more; checking the local sources when the user comes back belongs to the runtime's owner, with step 6.

### Reveals

A reveal first calls `syncRoots()`, so the roots match the owners' published values in that Swing step, then reveals as today, loading rows below the root on file work.

- **A script not found under the Scripts root** lists the loaded Scripts folders again once and tries again, as `revealLocalPath` does today. A tool the Tools menu makes is navigated to without the tree being told (`ToolsMenu:90`), and Show in Project finds it this way.
- **A path under a Scripts root not shown yet** asks `InstanceFolders` to read again, waits for that read, calls `syncRoots()` and reveals. This replaces `ensureScriptsRoot` and its pending fields.
- **The caller's validity, to the last step.** `LazyFileJTree.revealItemPath` takes the caller's `stillWanted` check and asks it in the Swing step that selects, expands, scrolls and focuses the row (`LazyFileJTree:462-471`). For a navigation, that is its context as it was when it started. A reveal overtaken while rows load below its root changes nothing on screen.

### `LazyFileJTree`

- `refreshRootNodes` and its reload of everything loaded give way to `updateRoots(roots, reloads)`. It keeps the nodes and items of roots whose source is the same, replaces the others, and loads again only the roots `reloads` names, each with `ROWS` or `BELOW`.
- A `BELOW` load under way is not narrowed by a later `ROWS` (as `LazyFileJTree:793-798` does today). An unloaded root stays unloaded.
- A root inserted or removed above the visible rows keeps the top visible row in place.
- `refreshRoot(String)`, `refreshRoot(item, below)` and `insertRootNode` go.
- The per-node loading stays: `revision`, `activeLoads`, the disposal of dropped results, and a descendant's failure kept from its parent.
- **Restoring expanded and selected rows** after a reload stays, with two changes. A restoration belongs to the interaction it started in: it captures the tree's interaction count when its reload began, not when its delayed work finishes (`LazyFileJTree:686-704`). And a reveal that selects its row ends any restoration under way, so a restoration that finishes later cannot put back the selection the reveal replaced.
- **`restoreItemPath`**, which script actions use to put back the rows they moved (`ScriptFileActions:453`), takes the action's validity. It checks validity, and that the node is still in the tree, in the step that selects or expands (`LazyFileJTree:802-815`). A cancelled restoration completes as cancelled, so the action's busy state clears.
- A test-visible count of loads per node, as `PageLoader.reads()`, lets tests count.

### The decompiled sources row

The row keeps its subscription to its decompiler's `cached` signal, recorded in SYSTEMS.md as an exception. The decompiler belongs to one runtime binding, which no signal announces (step 6), and the row is built for one binding and replaced with it. It subscribes when it is built and lets go when it is replaced or removed. On a fire it loads its root again only if the root's rows are loaded, collapsed or not; a root never expanded stays unloaded, where today it loads in the background.

### `findJrtModule`

Revealing a JDK class finds its module on file work before the reveal, instead of listing the JDK's modules on the Swing thread (`FileTreeView:525`).

### What is deleted

- From `FileTreeView`: `reloadProfile`, `refreshModpack`, `ensureScriptsRoot`, `hasScriptsRoot`, `pendingScriptsProject`, `pendingScriptsRoot`, `removeWorldListener`, `stopFollowingFocus`, `displayedProject`, `disposed` and the `Supplier<ProjectScope>` it is built with. The shown roots, the follows' handles and the `CurrentProject` take their places.
- From `MainWindow`: `changesRecorded` and its follow; the tree's call in `catalogChanged`, which keeps refreshing the editor tabs' identities and Search Everywhere; `refreshRuntimeSources`; the tree's part of `refreshProfile`. Its subscription to the item icons is removed when the window closes.
- `GameLogs.any` and the folder checks on the Swing thread.

### What stays

- `ScriptFileActions` refreshes the folders it changed and restores selection and expansion: the outcome of its own action (section 1).
- The busy gating of script actions, the relocation of open scripts, history and breakpoints, the creation parent, the duplication of unsaved drafts, the refusal for running scripts and breakpoint scripts, and deleting to the recycle bin.

## New in the systems

- **`InstanceFolders`**, a reading of the project scope (section 2), with its owner table row.
- **`FileReading.refresh()` returning a future** of the read it asked for.
- **`FileReading`'s publication made one step with closing and newer requests** (listed in "Where the code still differs"): a `close` or a newer request between its check and its publication no longer lets one more value out. `InstanceFolders` is the reading that waits on `refresh()`, so this belongs here.
- **`WorldReading.published()`**, the world as read last, without blocking.
- **`ChangeRecord.count()`**, the number of changes in effect, published without the record's lock.

## Decisions

| | Decision | Recommendation |
|---|---|---|
| D1 | How the roots are decided | Computed on the Swing thread from owners' published values; no read of the tree's own |
| D2 | The runtime binding | `runtimeChanged` stays a call that computes the roots; a signal for the binding comes with step 6 |
| D3 | The three facts that need the disk | One reading, `InstanceFolders`, read when the project opens, on the user's return, on the game connecting or playing another world, and after Companion made the scripts folder |
| D4 | The decompiled sources row | Keeps its subscription to its own decompiler, recorded as an exception, until the binding has a signal; a root whose rows were never loaded stays unloaded |
| D5 | A project retired without a switch | Not a case: `retire` is followed by `makeCurrent` in the same switch (`CompanionApplication:700-718`) |
| D6 | The Logs row and the World root | Appear, or go, when the game connects or plays another world, and when the user comes back after logs or `saves` were made or deleted. Not while the user stays in Companion with no game connected. |
| D7 | Architecture rules | `SystemsRulesTest` counts calls to `Signal.subscribe` in `ui/` per file, with how many each file may make and why. Subscriptions to notifications and script runs, which are events, are not counted. The shared-pool rule also catches `CompletableFuture.delayedExecutor` without an executor; its three calls move to `Workers.later`. |

## Finish line

Each is a test along the user's path, unless it says otherwise:

- the window is built as the application builds it and shown offscreen (`UiTestScope.show`);
- loads are counted per node from the action until the tree is settled;
- the user's return is told through `WindowFocus.returned()`.

**New behavior.** These are expected to fail on today's code; each is run there first to confirm.

1. **Singleplayer world.** The Scripts, Mods, World and one Runtime archive rows are expanded. Joining another world whose game rules or datapacks count differently loads the World rows once, after the world's reading published it. No other node loads, and the archive is not indexed again. Joining a world with the same counts loads nothing.
2. **Server.** The game plays a singleplayer world, with the World rows expanded. Joining a server keeps the World root; its rows load when `playing` changes and again when the server named its datapacks, and no other node loads.
3. **The user coming back** lists the loaded Scripts folders again.
   - A Logs row appears after a first log, as a load of the Modpack root's own rows, and goes when the logs were deleted.
   - A World root appears after `saves` was made, and goes when it was deleted.
   - Nothing else loads.
4. **A count-only update during a load.** A change recorded while the Mods row loads lets that load finish and does not start it again.
5. **The catalog failing** removes the rows it gave, as a load of the Modpack root and the rows below; no other root loads.
6. **An unrelated update during a load.** A roots update while a Runtime archive loads lets that load finish.
7. **No disk on the Swing thread, and no lock.** Computing the roots after a recorded change, a catalog, `PLAYING` and the window opening touches no file on the Swing thread. With `InstanceFolders`' read held, and with the change record's writer held in a flush, the Swing thread answers, and the roots show the last published values.
8. **A reveal overtaken** while rows load below its root selects nothing.
9. **Restoration after a reveal.** A Scripts reload whose restoration still loads rows when a reveal selects a Modpack row leaves the reveal's selection.
10. **A script action overtaken.** A move whose project is replaced before its rows are put back selects and expands nothing, and the action ends.
11. **The first or last change** makes the Modpack root appear or go without loading any other root again.

**Kept behavior.** These pass on today's code and must keep passing.

12. **A change recorded** loads the Modpack root's own rows once and nothing below. Show in Project reaches the Changes row right after the first change.
13. **A catalog captured** loads the Modpack root and every row loaded below once, and refreshes the editor tabs' identities and, while it is shown, Search Everywhere. Show in Project reaches a mod of the new catalog right after it became ready. Capturing again while a catalog is shown loads nothing.
14. **A runtime binding installed or closed, or local sources found again** after a class lookup found a changed archive, replaces the Runtime and decompiled sources roots, with the label Runtime or Sources. A navigation queued for the new binding reveals its row.
15. **A project switch** shows only the new project's roots.
16. **The World root without `saves`.** On a server it shows without `saves`. The connected game playing a first singleplayer world adds it.
17. **The first script created** from the tree, which makes the Scripts folder, shows the Scripts root and is revealed.
18. **A tool made from the Tools menu** into an already loaded `tools` folder is found by Show in Project.
19. **Show in Project for every kind of target**, each selecting, expanding, scrolling to and focusing its row:
    - a mod, other namespaces, single-kind content, configuration, resources, logs, changes and key bindings;
    - the World tabs, and the fallback to the World root for a tab it has no row for;
    - a library, a module with several sources, and a JDK class;
    - a local file, an archive entry and a script folder.

**How reads are held.**

- A row load runs on the file workers: fill them with blocked tasks before it runs, released in `finally`, or use a latched row source, as `RootRefreshTest` and `FileTreeRootPreparationTest` do.
- `InstanceFolders` reads on the owners' threads, which a test fills the same way.
- The change record's writer is held by a test file system or a blocked flush, whichever the existing `ChangeRecord` tests use.
- No production hook is added for a test.

## Tests that change

| Test | Change |
|---|---|
| `FileTreeRootPreparationTest` | Becomes the case of a Scripts folder made by Companion: the reading reads again, the root appears, and nothing else is rescanned; a switch while the reading reads shows only the new project's roots |
| `FileTreeRefreshTest` | Builds the tree with a `CurrentProject` instead of calling `reloadProfile` |
| `RootRefreshTest` | Tests `updateRoots` with `ROWS` and `BELOW`, `BELOW` under way not narrowed by `ROWS`, and an unloaded root left unloaded |
| `LazyFileJTreeTest` | Ported from `refreshRootNodes` to `updateRoots`, keeping its cases |
| `LocalModSourcesTest`, `ScriptFileActionsTest`, `NavigationOperationTest`, `ProjectSwitchLifecycleTest`, `FileTreeViewMenuTest` | Build the tree with a `CurrentProject` |
| `FileReadingTest` | Gains `refresh()`'s future (completed, passed on when overtaken, failed, cancelled on close) and a close or newer request between a read and its publication |
| `ChangeRecordTest` | Gains `count()` answering while a save is scheduled and its writer flushes |
| `SystemsRulesTest` | Gains the rules of D7 |

## One PR, its commits

Stacked on step 1, which changes `NavigationService` too. The risk is in `InstanceFolders` and the wait after Companion makes the scripts folder, and in keeping rows whose source is the same. Each commit compiles and passes:

1. `FileReading`: `refresh()`'s future and its publication made one step with closing and newer requests; `WorldReading.published()`; `ChangeRecord.count()`; `InstanceFolders`.
2. The kept-behavior tests (12 to 19), passing on the old tree.
3. The move: `LazyFileJTree.updateRoots`, row sources and restoration; the roots computed by `syncRoots()`; the follows; reveals with their validity; `findJrtModule` on file work; `MainWindow` and `CompanionApplication` without their pushes; the tests that change; the new-behavior tests (1 to 11).
4. The architecture rules (D7) and the three `delayedExecutor` calls on `Workers.later`.

## Not in this

- The runtime binding as state with a signal, and the other `CompanionUi` calls; they come with the split of `CompanionApplication` in step 6.
- Restructuring `LazyFileJTree` beyond `updateRoots`, row sources and restoration.
- `makeCurrent` firing the current project's signal while holding `lifecycleLock`, listed in SYSTEMS.md for step 6.
