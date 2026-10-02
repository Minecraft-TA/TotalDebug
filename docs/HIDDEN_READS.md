# No read for a hidden inspection page

Step 5 of the cleanup after the systems migration ([SYSTEMS.md](SYSTEMS.md), "After the migration"). Written on 2026-10-02, revised after a review by Codex.

## What is wrong

An inspection page reads its subject from the game through `InspectionSession`. Three of its reads ignore whether the page is shown:

- **When the compiler becomes ready.** A page that cannot read yet waits for `readiness.changed()` and then calls `refresh()` (`InspectionSession:327-329`), also while hidden. A page opened from the game, then hidden behind another tab while the index loads, runs a script in the game for nobody.
- **Live reading polls.** The live timer, when it finds the page hidden, restarts itself to look again after the chosen interval, 0.5 to 5 seconds (`InspectionSession:450-457`), through the `visible` supplier the page passes (`SubjectPanel:383`).
- **A tool created from the page** reads when its file is made (`InspectionSession:284`), also when the user left the page meanwhile.

SYSTEMS.md's rule (section 3): no read for a hidden page; a page reads through its loader, which reads once when shown again.

## The change

- **The session asks for a read through a signal, `readWanted()`.** It fires it in three cases: the compiler's readiness changed while it waited, the live interval after a read passed, or a tool was created. It no longer calls `refresh()` for any of them, and marks the read as wanted.
- **The page follows that signal through the loader it already has**, with `starts(session.readWanted(), session::readIfWanted)`: the loader's entry for work a page runs itself, with its own runs and cancellation. A shown page reads at once. A hidden one reads once however often the signal fired, at the end of the Swing step that shows it again. GitHub's Codex found that the first version used `updates`, which is for redraws from memory (#130).
- **The session checks the read is still wanted** when the page asks for it. Any read since or disposal answers it; switching live reading off answers only the live interval's request, not one the compiler or a new tool asked for.
  - A read the user starts in between is not replaced by the one asked for earlier.
  - A live read asked for while hidden is not started after live reading was switched off.
- **The `visible` supplier goes**, and with it the poll.
- What the user asks for, as Read Again, the side, choosing a tool or switching Read Live on, still reads at once: the page is shown when the user acts on it. A read already started finishes its tools after the page is hidden; that is the same read, not a new one.
- When navigation shows a hidden page whose session wanted a read and reads it anew in the same step, the wanted read starts after that step and finds it answered, so the game is read once. A redraw the page missed still runs as it is shown, before the step goes on, as a navigation may choose a tab it adds.

The loader gained one entry, `starts`, beside `updates`; the Project tree's listing of its Scripts folders on the user's return moved to it too, and `PageLoader.redraws(page)` became `withoutRead(page)`.

## Measured: the World page's two reads

SYSTEMS.md listed the World page following both the datapacks and the world's reading, so that one change could read twice. Measured on 2026-10-02 with the page shown:

- The server naming the world's datapacks: 1 read.
- Companion writing the world's datapack selection: 2 reads. The datapacks' signal reads once, then the world's reading, which follows the datapacks, fires after it read the new `level.dat`.

These count the page's loads (`WorldPanel.reads()`); a load takes the world's published reading and reads its icon again.

Both follows are needed: on a server only the datapacks change, and the world's own files only through its reading. The second load is the cost SYSTEMS.md accepts for a follower of "may have changed" signals (section 1), here after a write the user made.

Codex proposed a condition on the datapacks' follow, for example only on a server or with datapacks the server named. It would save the first load only for a world the game does not play; in the measured case, a world the game plays, both loads stay. Its correctness would rest on every transition between those states. Not taken: the load stays, and the row moves to the kept differences with these numbers.

## Finish line

1. **Readiness while hidden.** A session waits for a compiler that has no index. The compiler's readiness changes: the session asks for a read and does not read. Fails on today's code.
2. **Live while hidden.** A live page that is not shown reads nothing over several intervals; shown, it reads.
3. **A read no longer wanted.** A live page's interval passes while it is hidden, then live reading is switched off: shown, it reads nothing. Fails without the check.
4. **Kept:** `SubjectPanelTest`.

The tests count the reads through the snippets service the session is given. Those reads fail, as no game runs.
