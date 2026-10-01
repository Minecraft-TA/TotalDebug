# Document tabs open with what they show

Step 1 of [SYSTEMS.md](SYSTEMS.md#after-the-migration). A document tab is a script, a resource, a local source file or a configuration file. It is opened with what it shows:

- its kind's open read runs on file work before the tab exists;
- the tab is built complete on the Swing thread;
- its position is placed in that same step.

## The decision behind this plan

Written on 2026-10-01 and rewritten on 2026-10-02. The first version built a tab empty and filled it through `PageLoader` later. Four reviews by Codex then each found new cases in the contracts that this needed:

- when a read counts as shown (`next()`, `firstShown()`, `showing()`);
- placing a position into a tab that may not have read yet (`place()` with the caller's validity at every step, navigation futures to cancel, the window shown first);
- read-only tabs that follow their file (digests, updates in place that keep caret, zoom and frames, a viewer turning into an editor).

Like the file watchers removed in #122, these were mechanisms the plan invented. Most findings were about them, not about the code they replaced. A fifth review, of this version, found no serious problem and two more things to leave out: folding the pack editor's first read into the open read, and a `PageLoader` option for tabs that start with their content.

Decided with the user on 2026-10-02: a tab opens with its content, as decompiled classes, moved scripts and created scripts already do (`NavigationService:560-580`, `:589`, `:608`). Nothing waits for a tab to become ready, because a tab is never anything else.

## The tabs today

Seventeen kinds of tab implement `IEditorPanel`. The pages (World, Mod, Logs, Changes and the rest) follow state and read through `PageLoader`; they stay as they are. Four document tabs read on their own:

| Tab | How it reads today | Problems |
|---|---|---|
| `ScriptView` | Its constructor reads the script through `ScriptFiles` | Navigation checks that the file exists and builds the tab on the Swing thread (`NavigationService:630-645`). A moved or created script is read on file work (`:589`, `:608`). |
| `CodeView`, a local `.java` file | `reload` reads on file work and keeps its own `ready` future | A tab closed before its read finishes still gets its text. A failed read leaves a blank tab, and its `ready()` fails the navigation, which reports it (`EditorTabs:198`, `NavigationService:531`). |
| `ResourceView` (`ResourceViewPanel`) | The constructor starts a read with its own task, cancellation, `disposed` flag and pending offset; a failure shows its message with Retry | Several (below) |
| `ConfigFileView` (`ConfigFilePanel`) | A `PageLoader` page that reads whenever shown; `ConfigTextEditor.load` keeps unsaved text | It never disposes its loader. A caret placed before its first read was suspected; the test of finish line 16 shows it lands, since `EditableTextPanel.load` keeps the caret. |

`ResourceViewPanel`'s problems:

- **File access on the Swing thread:** it checks the file's time (`ResourceViewPanel:142-149`) and whether a local file lies in a pack (`ResourcePaths.of`, `:152`, `:171`).
- **Unsaved edits lost.** Navigating to an offset in a local file written since replaces the view, also an editor with unsaved changes, without asking (`:125-131`).

`IEditorPanel.ready()` is implemented only by `CodeView`. `EditorTabs.focusOrCreateIfAbsent` and `replacePreview` wait for it (`EditorTabs:186-212`).

## The design

### Opening a tab

Each kind of document tab has an open read, a static method that runs on file work and returns what the tab shows, or fails with the reason:

| Kind | Open read | Returns |
|---|---|---|
| Script | `ScriptView.read(context, path)` | The resolved path, the text and the saved snapshot, through `ScriptFiles` |
| Resource | `ResourceView.read(context, source)` | The decoded content; for a local file, the pack it lies in and its resource path; whether a pack editor edits it |
| Local `.java` | `CodeView.read(path)` | The text |
| Configuration file | `ConfigFileView.read(path, owner)` | The text, within the size limit `ConfigFilePanel.readFile` applies |

The read checks whether the file exists, in place of the Swing thread. A missing file fails it with "File does not exist".

A navigation that opens a document tab goes in five steps:

1. **An open tab first.** It looks on the Swing thread for an open tab of the target. If there is one, it goes on as "An open tab" below, with no file access.
2. **The open read.** Otherwise it runs the kind's open read on file work.
3. **Its context again.** It checks its context again, as every navigation route does: project, runtime, navigation revision, file-operation admission.
4. **An open tab again.** It looks for an open tab of the target again, and uses that one if another navigation opened it meanwhile.
5. **The tab.** It builds the tab with what was read, adds it, and places the position.

**A failed open read** fails the navigation with its reason and opens no tab, as a script's does today. A resource that cannot be read no longer opens a tab with its message and Retry; the navigation's failure notification says why.

**The constructors** take what was read and do no file access. `ScriptPanel` stays lazy and is built on the Swing thread, as today.

### An open tab

- **An editor** (a script, a configuration file, a pack editor) holds what the user edits. A navigation places its position in what the tab shows, at once. Nothing is read again: a read would replace a draft.
- **A read-only text tab** (a text resource or a local `.java` file) that a navigation asks to show at an offset reads its text again first, on file work, and replaces it before the offset is placed. A log the game wrote to since then shows the offset in its new text, as today. Only the text is read again: what kind of tab it is stays, so a folder that became a pack shows its editor once the file is opened again. A navigation without an offset only focuses the tab.
- **Positions.** An offset of zero means "no position" for resources and configuration files and "the start" for scripts and `.java` files, as today (`NavigationService:644`, `:668`). The plan keeps that.

**A read-only tab does not otherwise follow its file.** It shows the file as read when it was opened or last navigated to. Mod archives do not change while the game runs, and the logs have their own page, which reads whenever shown. SYSTEMS.md records this as a kept exception, with this reason.

### Placing a position

- **When.** The position, an offset or a saved view state, is placed in the Swing step that built or focused the tab, after the navigation's context check.
- **The queued move.** `AbstractTextViewPanel.navigateToOffset` queues its move once more, so that the text is laid out first (`AbstractTextViewPanel:187`). The navigation's context is checked again in that queued step, so an overtaken navigation moves no caret.
- **The execution line** of a runtime source is placed the same way (`NavigationService:578`).
- **Completion.** A navigation completes once the position is placed. History then captures the placed caret. Back restores a saved view state the same way, since the tab shows its content as soon as it is focused.

### What follows the file afterwards

Nothing changes in `PageLoader`.

- **A pack editor** keeps its loader as it is.
  - It starts read-only with the opened content. It reads the pack's copies when first shown, after it subscribed to the change record, the packs and the working pack, so nothing that happens meanwhile is missed.
  - A failed copies read stays a notice in the editor, which still shows the original, as today (`PackResourceEditor:323`). That happens, for example, before any world exists, where a data resource has no pack to save into (`ResourceEdits:214`).
  - Offsets do not wait for the copies. An archive entry carries no position (`NavigationTarget:180`), so only a local file opens at an offset. A local file in the instance's resource packs or datapacks is its own pack copy (`ResourceEdits:231`). A local file elsewhere, as in a folder mod or an external pack (`ResourcePaths:54`), may show a working pack's copy once the editor read it; the caret then keeps its offset, clamped to the copy's length, as `EditableTextPanel.load` keeps it today.
- **A configuration file** keeps its loader, which reads whenever shown and when the user comes back, and keeps unsaved text. It starts with the open read's text. Its first read, when the tab is first shown, finds the same text, and `EditableTextPanel.load` leaves equal text and its caret alone (`EditableTextPanel:55-66`), so the placed offset stays. `ConfigFileView` gains `dispose`.
- **A script** follows nothing. `ScriptFiles.save` refuses a file changed since its saved snapshot, as section 1 asks of writes.

### Previews

- `EditorTabs.replacePreview` takes a tab already built by its open read.
- `NavigationService.relocatePreview` therefore reads every kind of replacement on file work, as it already does for scripts.
- The saved view state is restored when the replacement is installed. Resource and configuration tabs gain view state for their text, caret and scroll, which they lack today (`IEditorPanel:53`); an image keeps none, as today.

Nothing waits for a tab to show, so a preview that is not selected never holds up a file operation.

### What goes

- `IEditorPanel.ready()` and every wait for it in `EditorTabs`.
- `ResourceViewPanel`'s `loadTask`, `pendingOffset`, `loadedModified`, `modified()`, `disposed`, cancellation and Retry.
- `CodeView.reload` and its `ready` field.
- The existence check on the Swing thread in `openLocalFile`.
- The three ways scripts were opened. One open read serves all three routes, and each route keeps its own admission. A moved or created script keeps the checks it has today: they allow the project's switch preparation, refuse its replacement or retirement (`NavigationService:586`, `:604`), and dispose a duplicate result.

## SYSTEMS.md with this PR

- **Section 3:** "Navigation never reads files" becomes "Navigation never reads a page's files". A document tab is opened with what it shows, through its kind's open read on file work, before the tab exists. A read-only text tab reads its text again when a navigation places an offset in it.
- **Kept, with their reason:** a read-only tab shows the file as read when opened or last navigated to.
- **"Where the code still differs"** loses the rows of step 1.

## Decisions

| | Decision | Recommendation |
|---|---|---|
| E1 | How a document tab gets its content | Read before the tab exists, by its kind's open read; the tab is built complete |
| E2 | A read-only tab and its file | Its text read again when a navigation places an offset in it; otherwise not followed, recorded as kept |
| E3 | Editors and their file | A pack editor and a configuration file keep their loaders unchanged; a configuration tab's first read finds its open text and changes nothing; a script is checked at save |
| E4 | A failed open read | Fails the navigation with its reason; no tab with Retry |
| E5 | Placing a position | In the Swing step that built or focused the tab, with the navigation's context checked again in the queued caret move |

## Finish line

Each is a test along the user's path: the window built as the application builds it, shown offscreen, the tab opened through `NavigationService`.

**New behavior.** These are expected to fail on today's code; each is run there first to confirm.

1. **A script opened from the tree** is read on a file worker, which the test records as `ScriptFileActionsTest` already records threads.
2. **A resource editor with unsaved changes**, whose local file another program changed, keeps the changes when a navigation goes to an offset in it.
3. **Opening a local resource** does no file access on the Swing thread: neither its time nor `ResourcePaths`.
4. **A moved resource preview** that is not selected: the move completes, and the preview shows its saved caret and scroll when selected.
5. **A configuration tab closed** disposes its loader.
6. **An open script with unsaved text whose file was deleted** is focused by a navigation, with its draft.
7. **A resource or local `.java` file that cannot be read** fails the navigation with its reason and opens no tab.
8. **Back to a resource or configuration tab** restores its caret and scroll.

**Kept behavior.** These pass on today's code and must keep passing. Two of them were expected to fail and did not: a configuration file opened at an offset, and two navigations in a row.

9. **A log the game wrote to since:** navigating to an offset in it shows the offset in the new text.
10. **A file that no longer exists**, as from history, with no tab open for it: navigating to it fails with "File does not exist" and opens no tab.
11. **A moved or created script** opens while the project prepares a switch, and is refused once the project is replaced or retired (`ScriptFileActionsTest:173`, `:235`).
12. **An open script with unsaved text** is focused by a navigation without being read again.
13. **A resource from an archive** reads its source and the pack's copies once when opened. Its pack editor reads again only after a change it missed (`ResourceTabReadsTest`, counting both reads).
14. **Back** to a script or `.java` tab restores its caret and scroll.
15. **A resource that cannot be copied yet**, as a data resource before any world exists, opens with its original text and the editor's notice.
16. **A configuration file opened at an offset**, as from a search result, shows the caret at that offset.
17. **Two navigations in a row** to different offsets in one tab, the first held in its open read, leave the caret at the second.

**How reads are held.** An open read runs on the file workers: fill them with blocked tasks before it runs, released in `finally`. No production hook is added for a test.

## Tests that change

| Test | Change |
|---|---|
| `ScriptViewTest`, `ScriptPanelDisposalTest`, `ScriptDiagnosticRefreshTest`, `EditorScriptRunServiceTest` | Build a `ScriptView` from what `ScriptView.read` returned |
| `ResourceTabReadsTest` | Counts the open read and the pack editor's later reads |
| `ApplicationNavigationTest`, `RuntimeInstallationTest`, `ScriptFileActionsTest`, `EditorTabsTest`, `NavigationOperationTest`, `UiDevHarness` | Build tabs from their open reads; where they held `ready()`, they hold the open read |

## One PR, its commits

The changes repeat one pattern across four kinds of tab, and the systems gain nothing. The risk is in the routes keeping their admission. Each commit compiles and passes:

1. The kept-behavior tests (9 to 17), passing on today's code.
2. The open reads and the routes through them, the queued caret move checking the navigation, `relocatePreview` reading every kind, view state for resource and configuration tabs, and `ready()` removed; tests 1 to 8.
3. SYSTEMS.md section 3 and its lists.

## Not in this

- Read-only tabs following their file (E2).
- Scripts read again while open, which needs a way to merge a changed file into a draft.
