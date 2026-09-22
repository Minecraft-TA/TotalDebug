# Block inspector prototype

Status: prototype implemented and audited on `codex/world-inspector-prototype`. The stable `1.21.1` checkout is unchanged.

## First experience

F6 on a placed block opens a separate Block Inspector window. It shows a representative item preview, name, registry ID, mod, coordinates, block state, and the inventory, fluids and energy exposed by that block. A face selector changes the capability view. Refresh captures new state; Live refreshes every two seconds while the window is visible. Class links open the existing source browser.

The initial selection uses the default, unsided capability context. A side-specific handler can expose different slots or no storage. This view describes what the handler exposes; it does not claim to map those slots back to an internal inventory.

F6 on entities and hovered items still opens source, as does `/decompile`. Item inspection, explanations, transfer probes, comparisons, arbitrary object fields and a public adapter API are outside this prototype.

## Ownership and bounds

- `WorldInspectionService` belongs to the Companion application. It correlates requests independently of the UI and class index, rejects late project/target results, expires requests and fails them on disconnect.
- Targets include a game-session identity. Refresh follows the selected position within that session. Leaving the world invalidates the target rather than silently observing the same coordinates in another world.
- `BlockInspectionCapture` reads typed capability interfaces on the owning Minecraft thread. There are no insert/extract simulations or reflective getter calls. It guards unloaded targets and unopened vanilla loot containers, including the other half of a double chest.
- Dedicated and integrated servers use the same request. Server inspection requires operator permission or the single-player/LAN owner. Without a supported server channel, a client capture is explicitly labelled Client copy. Permission denial remains an error.
- Captures are bounded to 64 slots, 16 tanks and 256 KiB encoded data. Larger inventories retain their total slot count and report truncation. Admission permits one server capture per 50 ms across all players. The wall-clock limit also permits inspection while an integrated server is paused. This limits scheduled work but cannot preempt a misbehaving mod callback.
- Resource preparation is a separate client worker. It retains winning models/textures and ordered additive atlas definitions in an immutable local ZIP. Metadata from an overridden lower texture is not inherited. Snapshot size and cache retention are bounded; temporary failures can retry after a cooldown.
- The window owns its preview renderer and closes it off the Swing thread. The renderer caches have explicit limits. It uses captured default-item model IDs and colors, not a claimed exact rendering of the placed block or every component-sensitive stack. Unsupported custom models remain unavailable while inspection data still works.

The wire versions change together to Companion 17 and Minecraft transport 6. Use the matching development mod and Companion. The published 3.0 pair is unchanged.

## Presentation

The window has one toolbar, a visual identity area, applicable state/storage sections, source links, and a capture-status footer. There are no diagnostic cards, raw JSON text boxes or empty storage tabs. Source navigation can become available after indexing; inspection itself does not wait for it.

## Checks

- Renderer regression checks cover pack priority, exact translucent pixel copying, header-based image limits and bounded cache eviction.
- Protocol tests cover capture round trips, invalid/oversized data and the selection/request/result exchange over both registered SCNet endpoints.
- Input tests cover short F6 taps, held-key suppression and draining queued presses while a menu is open.
- Request tests cover unrelated replies, project changes, disconnect, cancellation and request capacity.
- UI tests cover changing faces during an outstanding request, keeping errors visible during index updates and class-link actions. Preview tests cover recovery after switching to a missing resource pack.
- Resource tests exercise actual Minecraft resource-manager pack overrides, additive atlases, metadata and retention.
- `inspection` and `inspection-storage` are UI harness scenarios for both themes. Optional `totaldebug.previewResources` points to a Minecraft resource archive for visual review with real item renders.

Verification completed on 2026-09-23:

- Root `:check` passed, including packaging and build-logic checks. The normal suites reported 1,738 passing tests. Focused inspection/navigation tests, the full mod suite and both packaging checks passed again after the final interaction adjustments.
- A separate NeoForge 1.21.1 development world verified F6 opening the inspector, server-backed furnace state and inventory, item renders, paused-world refresh, Live observing a change to 23 iron ingots, the top face exposing one slot, source navigation, and rejection of the stale target after leaving the world.
- Both themes were reviewed with the `inspection` and `inspection-storage` fixtures. The storage fixture is illustrative; it does not claim a live modded energy/fluid smoke test.
- Independent standards and behavior reviews have no remaining material findings. The rendering pipeline was audited and committed separately before the inspector.

Remaining manual coverage before promotion: a large modpack's resource packs and custom models, modded energy/fluid blocks, unopened loot containers, unloaded targets and dedicated-server operator/non-operator access. Those paths have guards and resource/codec tests, but were not all exercised in a live server.

`:localBundle` produces the matching development JARs under `build/local-bundle`. Use a separate instance and the matching Companion, since the published 3.0 wire version differs. Nothing in this prototype's verification installs into the user's main instance.

## After this prototype

Use feedback on this window to guide the next slice: stack details and component differences, then pinned observations or comparisons. Add deeper machine explanations only once the basic inspection experience is useful and readable.
