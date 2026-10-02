# `GamePacks` publishes one snapshot

Step 4 of the cleanup after the systems migration ([SYSTEMS.md](SYSTEMS.md), "After the migration"). Written on 2026-10-02, refined after a review by Codex, which found no serious problem and confirmed that one record is needed: reading each field once into a local would fix `format`, but not the pages' pairs of reads.

## What is wrong

`GamePacks` holds what the game and its server named in six `volatile` fields: the resource packs, the version's datapack format, the datapacks, the world they were named for, the server's refusal, and the count of the server's datapacks the World page lists. Writers set them under the owner's lock, one by one. `gameDisconnected` clears five of them without the lock (`GamePacks:83-91`); it keeps the world the datapacks were named for. Readers read them one at a time, without the lock.

- **A reader can fail.** `format` (`:179-180`) reads a field twice (`this.datapacks != null ? this.datapacks.format() : this.dataFormat`, and the same for the resource packs). A disconnect that clears it in between throws a `NullPointerException` on a save (`ResourceEdits:672`).
- **A reader can mix two reports.** `WorldPanel:152-153` reads the datapacks, then the refusal. `PackResourcesPanel:111-112` reads the resource packs, then the datapacks. A report or a disconnect between the two reads gives a view of two different moments.
- **A pack file has a reader of its own.** `GamePacks.read` (`:318-334`) reads a folder pack's file or a zip entry with its own size check, where `LocalFileSource` and `ArchiveEntrySource` already read with a bound (`ContentSources.readBounded`).

## The change

- **One record, `GamePacks.Named`**, holds the six values. One `volatile` field publishes it.
  - Every writer builds the next record from the current one and replaces it under the owner's lock: `named`, `datapacks`, the `playing` follower, and `gameDisconnected`, which takes the lock now.
  - Each keeps today's transitions:
    - `named` tells the resource packs every time, and the datapacks only when the version's format changed.
    - A report counts only for the world the game plays.
    - The `playing` follower clears the datapacks, the refusal and the count only when the game plays another world than the one they were named for. It keeps the resource packs, the format and that world, asks outside the lock, and always tells the datapacks.
    - A disconnect keeps the world the datapacks were named for, as today.
  - The signals fire after the lock is released, as now.
- **Readers read the record once.** `format`, `unusedBecause`, `besideUnused` and `metadata` each take one record at their start and pass it to `enabled`. `besideUnused` uses that one record for all the files it checks. The getters (`resourcePacks()`, `datapacks()`, `worldRefusal()`, `serverDatapackCount()`) stay, each reading the record once.
- **`named()`** returns the record for a caller that needs two values from one moment. `WorldPanel` and `PackResourcesPanel` use it.
- **`GamePacks.read`** goes. `metadata` reads through `LocalFileSource` for a folder pack and `ArchiveEntrySource` for a zip.
  - Their bound gives the same limit, and a folder file that grows after its size was checked is now refused too.
  - Larger than the limit: `ResourceTooLargeException`, an `IOException` as before, with its wording (the file's name and "the 1 MiB viewer limit" instead of the full path and "1024 KiB"). `TextureEditor` shows it after "Invalid animation metadata:" as before.
  - A zip entry gone after `contains` found it: `FileNotFoundException("Archive entry not found: …")` instead of "… is gone".
  - The zip entry is opened with an unknown declared size (`-1`); its bytes are bounded as they are read, so no second opening of the zip is needed for its size.
  - `contains` stays, to find the pack that supplies a file, and no longer counts a zip directory entry as a file: a lower pack's copy is used then, where the old reader read the directory's empty stream.

## Is this the right size?

The record replaces six fields with one and the hand-made reader with the existing one; no mechanism is added. It doesn't change what fires or when. `PackSelections` reads one value per method and keeps its getters.

## Finish line

1. **A disconnect publishes one cleared record.** After `named` and `datapacks`, a disconnect leaves `named()` with no packs, format 0, no refusal and count 0, all at once (`GamePacksTest`).
2. **A report replaces the datapacks, their world, the refusal and the count together.** A refusal clears the datapacks and the count in the same record (`GamePacksTest`).
3. **The playing follower** keeps a datapack report named for the world the game plays when the connection announces that same world, and clears it for another world (`GamePacksTest`).
4. **A record taken before a change stays as it was**, and a follower that reads in its signal sees the new record (`GamePacksTest`).
5. **`metadata`** reads a zip pack's `.mcmeta` above a folder pack, refuses one over the limit, and skips a zip directory entry for a lower pack's copy (`GamePacksTest`). `ResourceEditsTest` keeps folder precedence and the oversized case.
6. **Kept:** `GamePacksTest`, `PackResourcesTest`, `PackSelectionsTest`, `ResourceEditsTest` and the World and pack page tests pass as they are.

The `NullPointerException` in `format` needs a disconnect between two reads of one field. That timing can't be forced without a hook in production code, so it is removed by construction, since `format` reads the record once, rather than shown by a test.

## One PR

One commit for the record and its readers, one for the reader. SYSTEMS.md: `GamePacks` leaves the list of owners that differ in section 1, and its row goes.
