# The last differences

Step 7 of the cleanup after the systems migration ([SYSTEMS.md](SYSTEMS.md), "After the migration"). Written on 2026-10-02 from a triage by Codex, each item checked against the code, then revised after Codex's review of this plan. Step 6 moved into A4 (decided by the user on 2026-10-02).

Three PRs. The first stacks on #128, the second on #129, which changes `PackResourcesPanel`, and the third on the second, as both change the catalog pages.

## 1. Saving waits for no disk

**What is wrong**

- `ChangeRecord.changed` schedules its save under the record's lock (`ChangeRecord:225-238`). `JsonStateWriter.schedule` and `flush` share the writer's lock, and `flush` holds it while writing the file (`JsonStateWriter:22-48`). While a save writes, the next change waits in `schedule` with the record's lock held, and every reader of the record waits behind it: `size()`, `changes()`, `original()`, and the resource editor, which reads the record on the Swing thread (`PackResourceEditor:274`). `GlobalConfig` and `InstanceState` use the same writer.
- `GlobalConfig.saveNow` holds the configuration's lock while it flushes (`GlobalConfig:313-315`).

**The change**

- **`JsonStateWriter` writes outside its state lock.** The state lock guards `pending`, `scheduled` and `closed` and is held only to read or replace them, so `schedule` returns at once. One drain path does every write, from the timer, `flush` and `close`:
  1. take the write lock, which orders the writes;
  2. under the state lock, take the newest pending snapshot and cancel the timer;
  3. write it, without the state lock;
  4. under the state lock, clear `pending` only if it is still the snapshot written.
  - A failed write keeps its snapshot pending, as today (`InstanceStateTest:69-87`): the next schedule or flush writes the newest one.
  - A write that starts after another writes the newer snapshot, so an older one cannot land last.
  - `flush` returns once everything scheduled before it was called is on disk. A snapshot scheduled while it writes is written by its own timer.
  - `close` marks the writer closed under the state lock, then drains. A `schedule` after that fails as today. A failed close opens the writer again with its snapshot pending, as today's close, which sets `closed` only after its flush succeeded: `GlobalConfig`'s reload keeps a usable writer when closing the old one fails (`GlobalConfig:260-263`).
  - A timer that already started on file work drains like any other write; after a close it finds nothing pending.
- **`ChangeRecord` keeps scheduling under its lock.** Building the snapshot and scheduling it in one locked step keeps the order of two changes, and scheduling now only copies the JSON and replaces the timer.
- **`GlobalConfig.saveNow` reads its writer under its lock and flushes outside it.**

**Not in this step: the index failure.** Moved back to A4 with the user's agreement on 2026-10-02. The triage put the index failure, published by `RuntimeIndexService` instead of `CompanionApplication.updateRuntimeIndexUi`, into this step. The review showed that publishing it correctly requires binding index work to the project that started it:
- a build of the old project can finish during a switch, before the switch clears it, and its failure would be accepted;
- a discovery failure is reported after the lifecycle lock was released and could cancel the next project's work under the old project's name.

That is the runtime binding's lifecycle, which A4 takes up with step 6. The follower stays until then, and its row in SYSTEMS.md moves to A4.

**Finish line**

1. A write paused inside the file write: `schedule` from another thread returns, and `ChangeRecord.size()` returns. Fails on today's code.
2. A scheduled, then B while A's write is paused, then `flush`: the file holds B when `flush` returns, and stays B after A's write ends.
3. A's write fails while B is scheduled: B is written next, and A is not written after it.
4. `close` while a write is paused, and a `flush` beside it: the file ends with the newest snapshot; `schedule` afterwards throws.
5. A failed close: `schedule` works again, and a second `close` writes the newest snapshot.
6. `GlobalConfig.saveNow` paused inside its write: a setter on another thread returns. Fails on today's code.
7. Kept: `ChangeRecordTest`, `GlobalConfigPersistenceTest`, `InstanceStateTest`. The writer's tests are new (`JsonStateWriterTest`), with the file write replaceable for a test.

## 2. Files off the Swing thread, and thumbnails by version

**What is wrong**

- **A replaced texture keeps its thumbnail.** `TextureThumbnails` caches by `ModResources.Resource` (`TextureThumbnails:40`), a record of the file, whether it is an archive, the path and the category (`ModResources:50`). Nothing says which version of the file it read. `ResourceBrowser` keeps one thumbnail cache for its life, so a texture replaced at the same path shows its old image after the listing refreshes. Its open archives are kept by path, too (`:39`).
- **A mod page and a pack page sort their resources on the Swing thread.** `ModPanel` and `PackPanel` read the list off it, then `ResourceBrowser.setResources(List)` (`:214`) prepares the rows (sorting, lower-cased paths, counts) on it. `PackResourcesPanel` already returns `ResourceBrowser.Prepared` from its read (`:117-121`).
- **File checks on the Swing thread:**
  - `Explorer.show` checks paths and opens the shell on the calling thread. Its four callers are Swing actions (`PackPanel:53`, `ConfigPanel:206`, `PacksPanel:484`, `WorldPanel:270`).
  - `DefinitionDetails.target` (`:379-385`) checks whether a root is a folder when no owned resource matches, for every file row it draws and on texture clicks.
  - `EditorLocation.forRuntimeClass` (`:134`) checks whether a runtime source is a folder. It runs from `DecompiledSource.location()`, which `NavigationService:581` calls while building the tab on the Swing thread.
- `ResourcePaths`, listed in SYSTEMS.md, is already read on file work (`ResourceViewPanel.read`). The row is wrong, not the code.

**The change**

- **The listing records each resource's version, and `Resource` carries it.** `ModResources.list` reads a loose file's size and modified time while it walks the folder, through the attributes the walk already has. It includes files reached through a link as today and follows no folder link. An archive's entries carry the archive's size and modified time, which its listing cache already keys on. Rows are matched by path (`ResourceBrowser:306-317`, `PackResources:243-273`), so a version in the record's identity changes no selection.
  - The thumbnail cache is keyed by that `Resource`.
  - Open archives are keyed by archive path and version, still closed together when no load is left.
  - A file replaced by one with the same size and modified time keeps its thumbnail. Archive times are compared in milliseconds, as the listing cache does.
- **`ModPanel` and `PackPanel` read `Prepared`**, as `PackResourcesPanel` does. `setResources(List)` goes. An empty or failed page shows `Prepared` of no resources.
- **`Explorer.show` runs on `Workers.files()`** and gives its result back on the Swing thread, where the callers show a refusal as now.
- **`DefinitionDetails`' appearance read prepares the fallback targets** of its files and textures. Drawing and clicks prefer a matching owned resource, as now, and otherwise take the prepared target.
- **The decompiled tab's location is computed on file work.** `openRuntimeSource` (`NavigationService:572-573`) continues the decompiled source on `Workers.files()` explicitly, where it computes the offset and the location, and passes both to `CodeView`. A plain `thenCompose` would run on the caller's thread when the source is already there.
- **Mod logos: kept, recorded.** `ModLogoIcons` caches logos for the application's life by file, entry and size (`:33-40`). Emptying it needs an owner that follows both the current catalog and the project switch, on the Swing thread, and a version would have to reach every logo caller. Released mod files carry their version in their name, so a logo changed at the same path, as in a mod folder under development (`ModFiles:54`), shows its old image until Companion restarts. SYSTEMS.md moves the row to the kept list with this reason.
- SYSTEMS.md: the `ResourcePaths` mention goes from its row.

**Finish line**

1. A texture listed and drawn, replaced at the same path with another size, listed again: the thumbnail shows the new image. Fails on today's code.
2. The same for a texture in an archive replaced at the same path, while other previews of the old archive are still loading.
3. A refreshed listing with a replaced texture keeps the selected row.
4. A mod page's and a pack page's resources are prepared off the Swing thread (the browser's prepare is checked for its thread).
5. A decompiled tab opened for a source already decompiled computes its location off the Swing thread.
6. `Explorer.show` returns while its file check is paused, and gives its refusal on the Swing thread.
7. Kept: `CatalogPanelsTest`, `ResourceBrowserTest`, `ModResourcesTest`, `PackResourcesTest`, `ModLogoIconsTest`, `PageReadsTest`, `ApplicationNavigationTest`.

## 3. A request waits only while its page is shown, and the last own reads

**What is wrong**

- **A key binding asked for outlives its page.** `KeyBindingsPanel.select` (`:253-280`) keeps the binding until a read lists it (`:305-307`). Leaving the page before the first read, through a navigation or a click on another tab, does not drop it. Applied later, it selects the old binding and clears the user's filter, check boxes and collapsed categories (`:271-275`). A generic request (`KeyBindings("")`) does not reach the panel (`KeyBindingsView:21-23`), so it does not replace one either.
- **A log file asked for outlives its page and the user's choice.** `LogsPanel.select` (`:196-209`) keeps a file that is not listed yet in `wanted`, which the next successful listing applies or drops (`:224-241`). A click in the file list does not drop it, and `select(null)` returns before it. The page lists again whenever it is shown or the user returns (`readsWhenShown`), so a request can replace what the user chose since.
- **A resource category asked for is lost on an empty listing.** `ResourceBrowser.setResources` applies the filter after its update (`:233-237`). When the category is not listed, the browser falls back to All, and that fallback is recorded as the user's choice (`:258`, `:281`). A category requested before the first listing is gone when that listing is empty or failed.
- **`ModPanel` reads its logo on its own** (`:362-366`), started by every `rebuild`, also from the constructor and while hidden, and shows it unless the page was disposed. An older read can replace a newer summary's header, also after a rebuild for a mod without a logo or a removed mod, which starts no read (`:198-212`, `:225-227`).
- **The Logs page's rows loader has no page** (`LogsPanel:170`). A listing that finishes while the page is hidden reads the shown file's rows.

**The change**

- **`PageLoader` keeps a page's request** (`loader.request()`): the value a navigation asked the page to select once a read lists it.
  - A new request replaces it, a generic one too, which only drops it.
  - The page applies it when a read lists the value, and drops it when a read that succeeded does not.
  - The loader drops it when its page becomes hidden after the request. Leaving the page, by a navigation or a click on another tab, ends what the request was for. Navigation's revision does not change on a click on a tab (`NavigationService:489-490`), and the loader already watches its page. `EditorTabs` selects a tab before navigation's `view.show` runs (`EditorTabs:166`), so a new tab is not hidden after its request; a page in a window not shown yet keeps its request until it is shown and hidden again.
  - The page drops it when the user chooses for themselves, such as a file in the Logs list.
  - `KeyBindingsPanel` and `LogsPanel` use it. `KeyBindingsView` passes a generic request on, and `KeyBindingsPanel` decides whether to keep the user's selection only after the request was applied or dropped.
- **A requested category waits only while nothing is listed.** `ResourceBrowser`'s and `ContentBrowser`'s requested category or kind settles against the listing shown when it arrives, if that listing has anything: selected when listed, otherwise All, and the request ends. Shown nothing, it waits for the first listing with something, which settles it the same way. A listing with nothing has no categories to choose from, so no click is lost by keeping the request; one with something settles it at once, so a click on All, already selected, is never overruled by a later listing. A category the user chose stays theirs as today.
- **`ModPanel`'s logo is read by a loader with the page** (`page(this)`). `rebuild` asks it to load, or cancels it for a mod without a logo or a removed mod; the newest request wins, and a hidden page reads its logo once shown.
- **The Logs rows loader is given its page.**
- **Kept: the Project tree's row sources.** Without them every reload of the Modpack root's rows, on a change count or the logs appearing, replaces Mods and Content. A load under way below them then starts again (`LazyFileJTree:685-688`), including the resource counts the Mods row computes from files (`ModTreeItems:223`, `:276-279`). They spare work and are correct. SYSTEMS.md's step 7 entry for them is replaced by a kept item.
- SYSTEMS.md: the rows for the navigation's selection, `ModPanel`'s logo and the Logs rows loader go. Section 3's selection rule says a request lasts while its page is shown.

**Finish line**

1. A key binding asked for while the first read is paused, then the page hidden by a click on another tab, then the read released: the binding is not selected and the filter stays. Fails on today's code.
2. The same with a generic Key bindings request instead of the click: the binding is not selected, the user's selection stays.
3. A log file asked for before it is listed, then the user selects another file, then a listing that contains the first: the user's file stays selected. Fails on today's code.
4. A resource category asked for before an empty listing, then a listing that contains it: the category is selected. Fails on today's code.
5. A category asked for while a listing without it is shown and a refresh is paused, then the refresh released with the category: All stays selected. The same for a content kind; fails on today's code for the content kind.
6. A hidden mod page constructed reads no logo until shown. A logo read paused across a rebuild: the newer logo shows. Paused across a rebuild to a mod without a logo or a removed mod: the monogram stays.
7. A Logs page hidden while its listing runs reads no rows until shown.
8. Kept: `CatalogPanelsTest`, `KeyBindingControlTest`, `PageReadsTest`, `NavigationOperationTest`, `ApplicationNavigationTest`.
