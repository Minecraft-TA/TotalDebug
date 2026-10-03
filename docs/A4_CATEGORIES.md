# A4: categories register themselves

A4 on the roadmap ([ROADMAP.md](ROADMAP.md)), with step 6 of the cleanup after the systems migration folded in ([SYSTEMS.md](SYSTEMS.md), "After the migration"). Written on 2026-10-03 from two inventories of the code at `2601a803`, then revised after three reviews by Codex, the last a pass for what is overbuilt (the user's requirement: lean infrastructure, every new type removing more than it adds). The user's decisions of 2026-10-03 are marked as such.

**Finish line of A4:** a category that reads is a package of its own. Adding one edits none of `ProjectScope`, `NavigationService`, `ModTreeItems`, `FileTreeView` or the Changes page; it adds one entry to `Categories.all()`. A category with messages adds its lines to the protocol's table, and its mod part is wired in `TotalDebugClient`, the mod's one place of assembly (the user's decision of 2026-10-03, dropping the mod's category list as more code than it removes). A category that writes also adds its kind of entry to the change record (`ChangeRecord.Target` and its stored form), which stays one sealed list with one codec until C3 decides how modules store their changes.

## What is wrong

**Companion names every category in central classes.**
- `ProjectScope` builds one field per category service (14 in all), registers the 9 game-message routes of #128 in `listen` (`:140-167`), and lists the 4 categories the Changes page labels (`changeLabels`, `:85-88`).
- `NavigationTarget` is a sealed list of 24 targets. `NavigationService` switches over them five times: availability of Show in Project (`:136-151`), the reveal (`:159-172`), opening the page (`performNavigation`, `:265-371`), the runtime check near `:529`, and the label of a failed navigation (`:906-934`). `NavigationEntry.requiresRuntime` (`:25-41`) treats an unknown target as needing the runtime, and `NavigationService` (`:500`) then leaves it out of history without one.
- The Project tree hard-codes the Modpack rows (`ModTreeItems.packChildren`, `:116-133`), one class per row, follows a fixed list of owners for them (`FileTreeView:132-139`), and has one reveal method per category (`:441-498`).
- `ui/components/catalog` holds every category's panels in one package: 31 files, 7,711 lines.
- `CompanionApplication` (1,276 lines) also runs the MCP server's lifecycle (`:944-1031`), which has a boundary of its own.

**The mod and the protocol do the same.**
- `ProtocolBindings` keeps a hand-written list per side, 21 bindings each (`:11-57`); five messages travel only through the server relay. `RelayedMessages` (`:32-45`) and `ServerOperations` (`:34-43`) keep central maps of the relayed operations, each saying "a new operation adds its messages here". Several messages travel both directly and through the relay (RUN_SCRIPT, STOP_SCRIPT, CHANGE, RELOAD), and their answers have relay directions of their own.
- `TotalDebugClient`'s constructor wires every category's handlers and publishers (`:70-147`).
- `CompanionAppClient` (812 lines) sends one method per category and keeps four listener setters (`:266-315`). A type that had no handler when the connection was set up is not bound until the next connection (`listenAuthenticated` binds `requests.keySet()` at `:381-433`).

**The deferred step 6 items** (SYSTEMS.md, "Where the code still differs"):
- The runtime binding has no signal; seven calls relay `runtimeChanged` to the window by hand, and the decompiled sources row subscribes to its decompiler as a recorded exception.
- `RuntimeIndexService.update` and `CompanionApplication.makeCurrent` fire under `lifecycleLock`.
- A failed index is told by a follower (`CompanionApplication.lastIndexStatus`), and the follower also acts on the status: on EMPTY or a stale local index it closes the current runtime (`updateRuntimeIndexUi`, `:1091-1112`).
- Search Everywhere searches again on every index status, also while hidden.

## The design

### A category

A category is a package with a factory per side. Companion creates a category's project part once per project, since a new project is built before the old one closes.

```java
// Companion: Categories.all() is a List<Function<ProjectScope, ProjectPart>>, e.g. KeyBindings::open
public interface ProjectPart extends AutoCloseable {
    default void routes(MessageRoutes routes) { }
    default List<ChangeLabels> changeLabels() { return List.of(); }
    default List<ModpackRow> rows() { return List.of(); }
    default List<Page<?>> pages() { return List.of(); }
    @Override default void close() { }
}
```

- **Services.** `ProjectScope` keeps a small map from a service's class to the service, beside its core fields: a part adds its services as it opens (`scope.add(KeyBindingControl.class, control)`), in the list's order, and others look them up (`scope.service(KeyBindingControl.class)`). A part may look up the services of parts before it; the mod page, which shows key bindings, configuration, content and resources, and the World page, which shows the packs, come after them. No wrapper type, no injection framework.
- **The core stays fields of `ProjectScope`**: the profile, instance state, change record, catalog, game location, write queue, change pipeline and game packs, which every category uses. The pipeline already receives the category with each change (`ChangePipeline:133`); nothing registers there.
- **Opening and closing.** Parts open in list order and close in reverse, each close attempted after another failed, with the failures added together. A part that fails to open closes the parts opened before it. The core keeps its order: the write queue drains before the instance state and the change record close. `ResourceEdits` becomes `AutoCloseable`, so its external-edit cleanup runs.
- **Routes** are #128's `MessageRoutes`: `ProjectScope.listen` registers the core's and each part's while the project is current.
- **Pages** (user's decision: categories own their navigation targets). Category targets leave the sealed core of `NavigationTarget` and implement `CategoryTarget`; the core targets (files, archive entries, runtime classes and lines, definitions, inspection, the runtime module node) stay a sealed branch with their exhaustive switches. A page declares:

```java
public interface Page<T extends CategoryTarget> {
    Class<T> target();
    CompletableFuture<Void> open(T target, PageContext context);
    default boolean requiresRuntime(T target) { return false; }
    default Optional<Reveal> reveal(T target) { return Optional.empty(); }
}
```

  A category target names itself (`label()`), as the label of a failed navigation. `NavigationService` and `NavigationEntry` take its runtime requirement, opening and reveal from its page; it is the one classification history uses too. A target without a page, or two pages for one target, fails when the project opens, not by a silent default.
- **Modpack rows** are built as the tree's roots are (SYSTEMS.md, the Project tree): a row declares its name, icon and position; a source computed on the Swing thread from what its services published, an immutable value holding the identity of what its children show (the catalog index, the runtime, the published snapshot), not only a count; whether it applies; and the signals that may change it (`List<Signal> changes()`). The Modpack root's source becomes the ordered list of its applicable rows' sources, and the root exists when a row applies. `CurrentProject.follows` takes a list of signals per project and rebinds them on a project switch; `syncRoots` builds a row again when its source differs. So a new category's row updates without editing the tree.
- **Search Everywhere** keeps its own category list until C3 (user's decision).

### The list

One explicit list (user's decision): `Categories.all()` in Companion. A new category adds one line. The mod has none (see "The mod").

### The protocol

- **One table declares each message once** (changed while building PR 1, by the leanness rule): its id, how it is made, which way it goes directly and which way through the relay. Both endpoints' registrations and `RelayedMessages` are derived from it; a new message adds one line beside its id in `CompanionProtocol`, which every category edits anyway to claim its ids. Per-category registration methods would add a class per category and remove no central edit. The server's operations stay the server's own list, so a dedicated server loads no client category (`ModPartsTest`).
- **A test** checks the table: every id of `CompanionProtocol` bound once, each class once, each message travelling somewhere; the direction refusals keep their tests (#134).
- **The mod's handlers.** A client category registers through `CompanionAppClient.on`. Binding is one per message type per connection, serialized with the connection's setup: a type registered after setup is bound to the current connection at once, a type registered during setup is bound once.
- **Sending stays bound to its connection.** Answers that come later, as changes and reloads, keep the connection they were asked on and are refused after a reconnect (`send(int, …)`, `:474`); `ClientRelay` keeps its checks after the hand-off to the game thread (`:39`) and before assembling chunks (`:79`). What goes: the per-category send methods, replaced by `send(connection, message)`, and the exact duplicates (the Ready guard beside `listenAuthenticated`, the second authentication check in `sendExecutionResult`, `sendChangeResult` and `sendReloadResult`).

### The mod

Not split (user's decision, 2026-10-03): `TotalDebugClient` stays the place that wires the mod's parts, which share what the game plays, the pack publisher and the relay, and react to the same game events; a category list there would need a lifecycle interface larger than the wiring it replaces. `CompanionAppClient` keeps its four single-listener hooks and its launcher code.

### The runtime binding as state, and the index's transitions

These go in two PRs, as they are the riskiest code in A4.

**The publication boundary.** The index's transitions decide under `lifecycleLock` and notify after every enclosing lock is released:
- A transition is computed and committed under the lock: the status, the runtime binding replaced, ownership accepted (`RuntimeBinding.acceptOwnership`), and what the status does to the current runtime. Closing the runtime on EMPTY or a stale local index moves from the follower (`updateRuntimeIndexUi`) into the transition, where it compares with the binding it read.
- The transition returns what changed, and the method holding the outermost `lifecycleLock` section fires it after that section ends, outside installation cleanup and outside the build's failure handling, so a follower never runs under the lock and an exception in a follower cannot turn a committed READY into FAILED. No general dispatcher. The callers that change:
  - in `CompanionApplication`: the constructor, `close`, `activateProfile`, `switchProject`, `attachSelectedProfile`, `handleRuntimeInventory`, `retryIndex`, `restoreOfflineRuntime`, `restoreOfflineAfterDisconnect` and `refreshChangedLocalSources`; the two admission paths fire after `ProjectScope.admit` returns;
  - in `RuntimeIndexService`: its public transitions, `update(Work, Status)`, `publishReady` (the installation it calls returns its changes to it) and `buildOrLoad`'s failure section;
  - `CurrentProject.set` splits assigning from firing, so `makeCurrent` fires the current project after its section.

**The runtime signal.** `ProjectScope` keeps the runtime binding it holds today and gains `runtimeChanged()`, fired after the transition committed; no second holder. The window follows it through `CurrentProject.follows` with one follower, which does in one Swing step what `runtimeChanged` does today (status bar, AST cache, the navigation service's stale-tab closing, the tree's runtime roots, the actions) and then drains the navigations queued while the runtime was missing, in that order. `createWindow`'s drain stays as is. Breakpoints keep their own step, as today. The seven relays go.

**The decompiled sources row** follows its decompiler's `cached` signal, rebound on `runtimeChanged()`, and reloads its loaded children when its decompiler stays the same, which `syncRoots` alone would keep; so a source cached for the same binding still shows.

**Index failures from their owner.** Each job, build or discovery before it, carries its admission: a token taken when it is admitted, with its project and the notification's source. The service accepts an outcome only for the job it admitted last. Accepting runs on the project worker, behind any switch under way: a committed switch invalidates the admission and the outcome is dropped; a vetoed one leaves it, and the outcome is published then. A newer live inventory, a rebuild or a restore of another runtime is a new job with a new admission, so an older discovery cannot clear it; a repeated restore of the same runtime, or a live announcement matching the job under way, reuses that job and keeps its admission. The admission is a field of the existing work (its identity, project and notification source), not a manager. Discovery and switching stay serialized on the project worker. `CompanionApplication.lastIndexStatus` goes.

**Search Everywhere** follows the index status through a `PageLoader` with the popup as its page, merged with the search `open()` runs.

### Not split

`CompanionApplication` keeps its project switching, game connection, launch, MCP lifecycle and runtime installation: their order of operations under `lifecycleLock` is the application's, and moving any of them would relocate code without removing any. The deferred split of step 6 ends here.

## PRs

In this order (user's decision on the order; the reviews split the runtime work and the pages, and cut the application's split):

| # | Content | Deletes | Risk |
|---|---|---|---|
| 1 (#134) | One table of the protocol's messages, direct and relay apart; the mod's handler binding one per type per connection; `send(connection, message)`; the protocol test | `ProtocolBindings`' and `RelayedMessages`' per-category lines, the per-category send methods, the exact duplicate guards | medium |
| 3a | The publication boundary at the named callers; `runtimeChanged()` and the window's one ordered follower; the runtime closing on EMPTY or a stale index inside the transition; the cached-sources follow rebound | the seven `runtimeChanged` relays, the decompiled row's recorded exception, the follower's runtime closing | high |
| 3b | Admission on each job, outcomes accepted behind a switch; failures published by the index service; Search Everywhere through a loader | `lastIndexStatus` and its follower branch, the popup's own subscription | high |
| 4 | `ProjectPart`, the service map and `Categories.all()`: services, routes and Changes labels off `ProjectScope`; opening and closing with unwinding | `ProjectScope`'s 14 category fields, `listen`'s category routes, `changeLabels` | medium |
| 5a | `CategoryTarget`, `Page` and `ModpackRow`; the existing categories moved onto them in place | `NavigationService`'s and `NavigationEntry`'s category cases, `ModTreeItems.packChildren`'s rows, `FileTreeView`'s per-category reveals | medium |
| 5b | The package split: `ui/components/catalog` and the category views of `model/` into one package per category, moved without change; `SystemsRulesTest` scanning the new packages | nothing; moved code | low, large |

Each PR states its production lines added and removed; an infrastructure PR that does not come out about even or smaller is reworked before it is pushed.

## Finish line

1. **A test-only category** with a service, a message each way, a page with its target, and a Modpack row whose count follows its service's signal: its service opens and closes with the project, its message reaches it, its page opens and needs no runtime in history, its row shows, updates its count and reveals. No central class names it.
2. **The protocol test** fails on a duplicate id, a changed id, a message on one side only, a relayed request without its operation, or a direct message refused in its direction.
3. **A handler for a type that had none** at the connection's setup receives the next request on that connection, once; a replaced handler receives it once; a registration during setup binds once. Fails on today's code for the first.
4. **Late answers:** a change answered after a reconnect is not sent on the new connection; a relayed request found stale after the hand-off to the game thread is not sent to the server.
5. **The runtime order** (kept, as today): after an installation, the window's refresh, the stale tabs' closing and then the queued navigations, each once, with a window created late and during a switch.
6. **The publication boundary:** the index status and the current project are fired with no `lifecycleLock` held, also when the transition ran inside an application section holding it; a follower that throws leaves the installed index usable. Fails on today's code.
7. **An old status cannot close a newer runtime:** an EMPTY status decided for one binding, delivered after another was installed, leaves the new one open. Fails on today's code.
8. **Index failures:** a build failing while its project is switching is not told; a discovery paused until a newer live job started does not clear that job; a switch the user vetoes leaves the current job and its failure told once; a repeated restore of the same runtime keeps the job's admission. Fails on today's code for the first two.
9. **The cached sources** of the same binding show without a new runtime.
10. **Search Everywhere** hidden with a query and a runtime: an index change does not search until it is shown, and then searches once with `open()`'s refresh. Fails on today's code.
11. **Closing a project** closes every part in reverse order, attempts the rest after one fails, drains writes before the state and the change record, and runs `ResourceEdits`' cleanup.
12. **The architecture test** finds a prohibited subscription in a moved category package. Kept: the navigation, history, `SubjectLinks`, project switch, startup and protocol suites, and `ModPartsTest`.

## Decided on 2026-10-03: lean A4

After #134 (the protocol as one table), #135 (the runtime's signals outside the lock) and #136 (the index's own failures), the user chose to stop the registry work: the category parts and service map (PR 4) and the pages, targets and Modpack rows from the categories (PR 5a) would each add more code than they remove, since every category would carry its own wiring that today is a few lines in a central switch. That pays off once categories come from outside Companion, so the registry is built with C3, when modules contribute rows and pages. A4 ends with the package split (5b): `ui/components/catalog` into one package per category, moved without change. The finish line above is C3's now; A4's is the three PRs and the split.

## As built (2026-10-03)

The user revised "lean A4" the same day: judged on cleanliness, not line count, A4 also gives each category its page. The stack, unmerged by the user's decision:

| PR | Content |
|---|---|
| #134 | The protocol's messages as one table; the mod's generic sends |
| #135 | The runtime's and the index's signals on strands, fired once the lifecycle section that changed them ended; one ordered window follower |
| #136 | The index tells its own failures; a failure found before a job counts only where the pending work was not replaced since |
| #137 | One package per category under `ui/categories`, with its panels and tab; the mixed tests split by category |
| #138 | Each category's `Page` opens, names and reveals its target; the targets stay plain data under a sealed `CategoryTarget` in `navigation` (the user's decision: catalog, pack and search code create them) |

Not done, by design:
- **`ProjectScope`'s typed fields stay**: a class-keyed service map would read worse than `project.keyBindings()`.
- **The Modpack rows and the tree's reveals stay in the tree package**: they encode how the tree is organized (row names, a mod page's tab groups, the other namespaces), which is the tree's; each page asks the tree to reveal its target. Rows contributed from outside come with C3, with their published sources and signals.
- **The mod keeps `TotalDebugClient` as its one place of assembly.**
