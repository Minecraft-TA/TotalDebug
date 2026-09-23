# World inspection

Status: first slice implemented on `claude/world-inspection`. The in-game F6 flow with a client and Companion still needs a manual run; see [Verification](#verification). The roadmap after the slice is direction, not committed release scope.

Companion should explain a running Minecraft world. Source code is one place to go when a deeper answer is needed. Inspection starts from something the player can see and answers the questions they actually have:

- What exactly am I looking at?
- What is different about this particular instance?
- What can it interact with?
- What is it doing, or waiting for?
- Which rules determine its behavior?
- What changed, and what caused that change?

Those questions guide the inspector more than the fields available on an object.

## Principles

**Definition, state and behavior are different subjects.** What furnaces generally do, what this furnace contains, and what happened while it processed something are three views. An item type and the particular stack in a slot are likewise distinct.

**Aspects overlap.** An item can be a battery, a fluid container, an inventory and a tool. A block can be a machine, a network member and a redstone device. An inspection shows only the aspects that exist: a sword has no empty fluid section. Mod support adds aspects; it does not require a separate inspector per machine.

**Connections matter more than properties.** An inventory distinguishes what it contains from what it exposes to automation on each face. A face is itself inspectable, and following it leads to the neighbor, the transfer rule and the destination.

**Evidence stays visible.** Every explanation is tagged with the kind of information it rests on:

| Kind | Example |
| --- | --- |
| Current fact | Output slot contains 64 items. |
| Reported reason | The machine reports that its output is blocked. |
| Derived result | The proposed output does not fit under the known slot rules. |
| Observed behavior | Three extraction attempts were rejected during this recording. |
| Possible explanation | Low energy may be preventing progress; the machine's full operating conditions are unknown. |

The inspector is not a universal guessing engine. An empty energy buffer alone does not prove why a machine is idle. Explanations appear only where the rules are known; otherwise the facts are shown without an invented cause. Idle machines and empty buffers are not warnings.

**The default view answers the likely question.** Summary, diagnosis, relevant state and relationships come first. Raw Java fields and source remain available underneath.

## Model

The mod and Companion share the model in `protocol/.../protocol/inspection`.

A **subject reference** names what is inspected. Its canonical text form is used for navigation, copying and future tool arguments:

| Subject | Form |
| --- | --- |
| Placed block | `block minecraft:overworld 12 64 -3` |
| One face of a block | `face minecraft:overworld 12 64 -3 west` |
| Entity | `entity <uuid>` |
| Stack in a hand, player slot, open menu slot or block slot | `stack hand main`, `stack player 5`, `stack menu 7 2`, `stack block minecraft:overworld 12 64 -3 2` |
| Stack without a world location (JEI, creative tab) | `stack detached minecraft:diamond_sword <encoded components>` |
| Item type | `item minecraft:iron_ingot` |
| Recipe | `recipe minecraft:iron_ingot_from_smelting_raw_iron` |
| Tag | `tag minecraft:item minecraft:logs` |

An **inspection** contains the subject, an identity header with code links, capture metadata, an optional diagnosis, aspects, notices, and an optional raw object graph.

- Capture metadata records the side, whether the data is authoritative or a client copy, the dimension, game time, wall time and build duration.
- An **aspect** has a stable id, a presentation hint, facts and links. Unknown hints render as a plain fact tree, so Companion needs no per-mod classes.
- A **fact** has a stable key, a display value and a canonical comparison value. Its role is state, volatile (progress, cooldowns) or identity (absolute location). Facts can link to other subjects and to code.
- A **diagnosis** has a state (working, waiting, blocked, idle, unknown), a headline and ordered statements. Each statement names its evidence kind, the facts it rests on, and the rule it applies with a link to the implementing code.

Diffs compare canonical values keyed by aspect and fact key. Comparing two different subjects ignores identity facts and hides volatile facts by default. Before-and-after comparison of one subject shows both.

The document is encoded as JSON, like execution results, and trimmed to a 4 MiB budget: the raw graph goes first, then fact children, then facts, with counts retained so the view can state what was omitted.

## Flow

Only the Minecraft client talks to Companion. The server is reached through the mod's NeoForge payloads, which also serve the integrated server. There is one path for both.

```
F6 → subject → Companion opens an inspection tab
tab → inspect request (request id) → Minecraft client → server payload
server: permission, rate limit, build at the end of the server tick
      → JSON, gzip, chunked forwarded payloads → Minecraft client → Companion
```

The client builds a client copy instead when the server lacks the mod or denies inspection. Client copies are labeled; they show only what the client has been sent.

The server never mutates while inspecting:

- Unloaded chunks are never loaded. An unloaded subject is reported unavailable; unloaded neighbors are skipped with a notice.
- Containers with a pending loot table are not read, because reading generates the loot.
- Transfer checks use the item, fluid and energy capabilities' simulate operations with copied stacks. Hoppers and droppers use those same capabilities under NeoForge, so the simulation follows the actual transfer rule.
- Recipe lookups use the recipe manager directly, not a machine's cached lookup.

Each provider runs in isolation. A failing provider becomes an error row in its aspect, not a failed inspection. Providers share a time budget, and fact, slot and probe counts are capped so a modded handler reporting thousands of slots cannot stall a tick.

## Permissions

Server configuration section `inspection`:

| Setting | Default | Effect |
| --- | --- | --- |
| `enableInspection` | true | Allows inspection requests from clients. |
| `inspectionOnlyForOp` | true | Requires operator permission. The single-player owner and LAN host are always allowed. |
| `probeTransfers` | true | Enables simulated transfer checks. Disable it if a modded handler changes state during simulation. |

Inspection can reveal the contents of any loaded container, so dedicated servers require operator permission by default. Every subject is validated on the server. Script execution keeps its own, stricter policy.

## First slice

Goal: *select a machine → inspect its output → follow the connected inventory → discover the rejected transfer → compare with a working machine.*

Scope:

- F6 opens an inspection of the looked-at block or entity, or the hovered stack. The runtime class is a link in the inspection header. `/decompile` keeps opening classes directly.
- Integrated and dedicated servers, with the client copy as fallback.
- Every block: state, block entity, ticking status, neighbor redstone signals, internal inventory, and per-face item, fluid and energy exposure with simulated insert and extract checks.
- Vanilla explanations: diagnoses for the furnace family and hoppers. Droppers, dispensers, chests and barrels, including double chests and pending loot, show their facts without a diagnosis.
- Stacks: count, durability, differences from the item's default components, and contents exposed through item capabilities.
- Item types, recipes and entities: identity and basic facts.
- Companion: inspection tabs with back and forward history, diagnosis with expandable evidence, aspect sections, links, raw fields on demand, before-and-after baselines, and side-by-side comparison showing only differences.

The slice produces no observed behavior. Transfer statements are derived results from simulation under known rules, and say so.

## Manual scenario

Use a creative test world.

**Broken line**

1. Place a furnace at `0 64 0`. Fill it with raw iron and coal, and fill its output with `/item replace block 0 64 0 container.2 with iron_ingot 64`.
2. Place a hopper at `0 63 0` facing east, below the furnace. Fill its five slots with iron ingots.
3. Place a second furnace at `1 63 0`. The hopper pushes into its west face, which exposes only the fuel slot.

**Working line**

1. Place a furnace at `4 64 0` with raw iron and coal.
2. Place a hopper at `4 63 0` facing down into a chest at `4 62 0`.

**Expected**

- The first furnace reports that it is waiting for output space. Its output is full as a fact. Its stack limit and the full hopper below are derived results, and the hopper is a link.
- Opening the output slot shows the stack with no differences from its item defaults. Back returns to the furnace.
- The hopper reports that its target rejects iron ingots because the fuel slot accepts only fuel, with a link to the rule's code.
- Following the connection shows the second furnace's west face.
- Comparing the two hoppers shows only facing, push target, transfer check, slots and state.

**Variants**

- An output of `iron_ingot[custom_name='"Special"']` shows the component difference that prevents merging.
- A powered lever next to the working hopper shows that it is disabled by redstone.
- An unopened loot chest reports that its loot is not generated, and still contains fresh loot afterwards.
- On a dedicated server, an operator gets an authoritative inspection. After `deop`, the player gets a labeled client copy.

## Implementation notes

The slice follows this design with these deliberate differences:

- One tree renders every aspect. Slots, faces, components and connections are rows with presentation-specific text rather than separate grid widgets, so every row shares the same keyboard, search and context-menu behavior.
- When all six sides expose the same thing, they appear as one "All sides" row.
- Compare with lists open inspections of the same kind. Baselines are kept in memory per project and compared within their own tab; comparing against a stored baseline of another subject is not offered.
- The F6 key mapping has a new id, `key.total_debug.inspect`, so an existing custom binding resets to F6.
- The provider time budget is one server tick. Warm inspections of the scenario took 1 to 5 ms; the first one took about 30 ms because of class loading.

## Verification

Automated: the protocol, mod and Companion test suites, the packaging test that checks the access transformer, and screenshots of the inspection scenarios in both themes (`uiHarness --scenario=inspection-machine`, `inspection-baseline`, `inspection-stack`, `inspection-compare`).

The manual scenario above was run on a dedicated development server. Inspections were requested from the server console, and their JSON output was checked. The results matched the expected diagnoses, including the component variant, the redstone variant, an ungenerated loot chest that kept its loot table, and an unloaded chunk.

Not yet run: pressing F6 in a client connected to Companion, JEI and creative-tab stacks, and the operator and client-copy paths with a real player on a dedicated server.

## Roadmap

These phases follow the first slice. Each needs its own design decision before it starts.

1. **Polish.** Reuse a preview tab for followed links, add breadcrumbs, and expose inspection and comparison as Companion MCP tools.
2. **Time.** Pin facts and sample them on the server within a tick budget. Record an interaction into a bounded buffer. Report rates as observed behavior, separately from stored amounts: a nearly empty buffer can supply a machine perfectly. Keep performance findings separate from state: idle, processed nothing recently, and slow updates are different findings. NeoForge has no general item-transfer event, so recording transfers needs either instrumentation or sampling.
3. **Recipes, tags, loot and provenance.** Follow a recipe or tag to the data pack resources that supply its effective definition, including tag contributors and replacement. Link ingredients to tags and tags to members. Explain which ingredient predicate fails.
4. **Client and server.** Compare the client's displayed state with the authoritative state, with both capture times and the synchronization rules that explain expected differences.
5. **Entities and players.** Attributes with base values and modifiers, effects, equipment, targets, owners, passengers, AI goals and navigation.
6. **Areas and overlays.** Select several machines or a region and summarize them. Draw selected bounds, faces, paths and missing multiblock positions in the world from Companion.
7. **Mod adapters.** A public provider API so mods and adapters can add aspects, reported reasons, networks and multiblock formation.
8. **Rendering and configuration provenance.** The resource pack that supplies a texture or model, and the source of an effective configuration value.
9. **Saved investigations.** Keep inspections, notes and comparisons with the project, and turn a repeatable investigation into a check.

Open questions:

- How to show script-driven recipe changes when no recording existed at load time.
- Whether non-operators should get a limited inspection, for example within reach distance.
- Whether to adopt NeoForge's test framework for automated in-world scenarios.
