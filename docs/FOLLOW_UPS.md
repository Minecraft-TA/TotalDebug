# Follow-ups after A4: what the old review issues still hold

Written on 2026-10-05 at `50aa2169` (A4 merged), revised after Codex's review the same day. Issues #56, #58, #78, #85 and #110 were written before A3 and the systems migration. Each item was checked against the current code; this plan fixes the ones where Companion tells the user something false about their work, or that cost a few lines, and leaves the rest in the issues.

## What the triage found

- **Fixed since:** #78 entirely (duplicate location notifications by #87, reload batches per owner by #92). From #58: the two-tab save conflict, the shared managed flag, `revert()` into a pack without `pack.mcmeta`, the size checks before reading a copy, the toolbar wrapping, the `.mcmeta` written beside a texture a higher pack supplies (at save time), `level.dat_old`, #61's multi-line failure message and 200-line entries, #62's Explorer feedback and `LinkLabel` keyboard use. Not reproducible: #56's hidden popup keeping its tooltip colours.
- **Kept in the issues** (design needed, or rare): pack overlays and `filter.block`; the Files tab following the world offline, which belongs with making its join cheaper (following the world as it is would join every pack again after each save of the world); tints beyond index 3, until their cost is measured; registries mods add under `data/<ns>/<modid>/`; server resource packs above the managed pack; Search Everywhere finding pack-only resources; `jij:` mods; an empty-string default against an unknown one; a live change whose answer a disconnect lost; list values checked by inference; generated geometry of pathological textures; form gaps after a UI-scale change; the Explorer render scenario.

## PR 1: resource packs say what the game will use

1. **A data edit into a world whose TotalDebug datapack is disabled.** A live data reload enables the managed datapack even where the player disabled it (`WorldDatapacks:75`, asked by `ResourceEdits:617`), as an assets edit enables the managed resource pack in `options.txt` while no game runs (`enableOffline`). A world-load edit sends no reload (`ResourceEdits:612-613`), and an edit into a closed world writes only the file (`:594-610`), so in a world that lists the pack as disabled those edits are never used, while `GamePacks` (`:235`, `:287`) counts the managed pack as used. The game enables a datapack it has not seen when it loads a world (`MinecraftServer.configurePackRepository`) unless `level.dat` disables it, so only a disabled pack is affected. **Change:** as the live path and the resource pack already do, an edit enables the managed datapack: a closed world's `level.dat` moves it from Disabled to Enabled (`LevelDat.update`), and a world-load edit into the world being played asks the data reload that enables it, its effect still being the next load. Where enabling fails, the result says why. One rule for all three paths, in `ResourceEdits`; `GamePacks` keeps counting the managed pack as used, which is then true.
2. **A texture saved into a pack that has its `.mcmeta` but no PNG**, or a static texture saved into an animated one, keeps showing the animation of the copy it showed before (`PackResourceEditor:535-538`, `TextureEditor:380`), while `ResourceEdits:305` keeps the pack's `.mcmeta`. **Change:** after a successful save the tab decodes the saved pixels against the pack it saved into (`TextureEditor.decode(bytes, saved.pack())`) on the file workers, keeping edits made meanwhile as `markSaved` does.
3. **A pack whose description is `[]` or `{}`** passes `PackFolders.isPack` (`:47`), which the game's codec refuses, so `CurrentWorld:119-125` can list it as enabled. **Change:** the check accepts what the game's text component codec accepts: a string, a non-empty array, or an object with content.

## PR 2: small truths

4. **A setting the catalog does not describe** gets `Restart.NONE` (`ConfigLabels:98-111`, `ConfigValues:97`, `ConfigEdit:317`), so its save says the game uses it without a restart. **Change:** an undescribed setting's restart is unknown, made in one place, and its result says the catalog does not describe it. A revert's result stays empty on success (`ChangeLabels:118` reads any text as "Not reverted").
5. **A tool's failure or output beyond 256 characters** is clipped for display (`ToolsMenu:36-46`); `InspectionSession:90` keeps the full text. **Change:** the Status and Output rows show the clipped text and copy the full one, through `CopyValue.setValue(display, raw)` ("Copy Value"). No protocol change.
6. **A numeric bound equal to `Integer.MAX_VALUE`** is read as no bound for every type (`ConfigEdit:190-196`), both in the rejection and in the table's "Accepts" column (`ConfigSettingsTable:91`). **Change:** `readableRange` names the bounds it has, for both; `ConfigEditTest:97` changes with it. Recording the numeric type stays in #56.
7. **A failure while listing worlds** reads as "no world has the file", and one world's failure drops the worlds after it (`ConfigSources:94-105`). **Change:** each world's failure is kept with its reason and the others are listed; a missing `saves` folder stays "no world". `ConfigPanel:341` and `PackConfigurationPanel:135` show the reason beside what they could list.
8. **Search Everywhere's module filter** derives a resource's owner from its namespace (`CatalogSearch:117-122`), though `Resource.file()` names the archive that holds it. **Change:** the owner comes from that archive through `CatalogIndex.resourceFiles`, when the listing is built; an archive several mods share, and Minecraft's own assets, keep their owners.
9. **An empty value with a non-empty default** is not shown as modified (`ConfigSettingsTable:85`), because empty text is taken for missing metadata. **Change:** the table uses whether the setting came from a specification (`:333`), not whether the text is empty.

## PR 3: a script's enum switch on another server (#85)

Confirmed by running it: javac's `$SwitchMap$` initializer guards each constant with `catch (NoSuchFieldError)`, but `ScriptBytecodeTransformer` (`:95-116`) routes the `GETSTATIC` through `ScriptAccessLinker`, whose `NoSuchFieldException` (`:54`) arrives as `BootstrapMethodError`; the switch fails even for constants that exist.

**Change:**
- The linker raises `NoSuchFieldError` for a missing field; an `Error` from a bootstrap method propagates unwrapped (JVMS 5.4.3.6), so javac's handler catches it.
- The link check knows, per instruction, whether a `NoSuchFieldError` handler covers it: `ScriptReferences` (`:37`, `:311`) keeps the members' occurrences with their method and offset instead of one entry per member, and a missing field is not reported where every occurrence lies in a `[start, end)` range such a handler protects. Wrong-static and access failures there are still reported. User-written handlers count the same.
- `ScriptLinkCheck.reason()` (`:159`) names a missing field as before, not as the `IncompatibleClassChangeError` it now is.

Tests: an enum built with three constants, run against two, untransformed and transformed (`ScriptBytecodeTransformerTest`); in `ScriptLinkCheckMembersTest`, the switch against the partial runtime, the same field used both guarded and unguarded, the range's edges, a wrong-static field inside it, and two switch tables in one class.

## PR 4: the mod's small items

10. **Fluid and energy amounts per face** (#56): `StorageReader` (`:116`) shows the unsided handler or one largest face, losing other handlers, equal or not. `SideReader` (`:79`) already reads every face and groups faces by what they allow (`:156`, `:168`). **Change:** those groups carry their handlers' contents; faces sharing one storage stay one group, within the fact limit.
11. **A language-only reload rebuilds the icon archive** (#110): Companion's quick language reload reaches `resourcesReloaded` (`ResourceReloads:110-113`), which marks the archive changed and captures every model and texture (about 8 s). **Change:** a successful quick language-only reload does not mark the archive changed; a language request that fell back to a full reload still does, and the catalog is still captured again for its translated names. The full reload's cost stays in #110.

## After the PRs

#78 is closed, and #56 and #58 are trimmed to what they still hold, with the commits that fixed the rest. #85 closes with PR 3. #110 keeps its main cost.
