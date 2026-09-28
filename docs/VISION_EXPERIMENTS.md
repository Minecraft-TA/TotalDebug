# Vision exploration and experiments

2026-09-23. Evidence and possible next steps for the [product vision](../VISION.md). These experiments do not implement the proposed product features or commit the larger architecture.

## Experiments performed

| Experiment | Result | What it establishes | What it does not establish |
| --- | --- | --- | --- |
| Live ATM10 registry and configuration queries | Create: 114 block-entity types associated with 214 blocks; Industrial Foregoing: 66 types; Mekanism: 154 types. Client/common configuration metadata was loaded; registered server configs had no loaded values in this client session without a joined world. | Installed mods can expose linked, useful catalog information before there is a placed object to inspect. Configuration needs a target and load state. | Counts of placed machines, server-effective values, or automatic mapping of every config value to its consumers. |
| Live resource provenance | Queried furnace models/textures and Mekanism steel-casing item model. Providers were `vanilla` and `mod/mekanism`, respectively. | A resource inspector can report origins from the active resource manager. | Complete reverse dependencies or faithful previews of custom renderers and shaders. |
| Project resource override | Rendered a furnace, applied a separate model JSON override that uses the existing gold-block texture on its top, and removed the override. 7,224 pixels changed; restoring the base roots produced zero pixel differences. | Existing renderer can support an edit/preview/revert workflow without changing installed archives. | Applying a resource reload to the actual game. The test modified only an ignored experiment directory. |
| Authored desktop extension | Eleven checks passed in a standalone Java harness. Compiled an authored Swing panel using Companion rendering/theme classes, retained the old revision after a compile error, replaced it with a corrected revision, exercised a checkbox action, and verified explicit owned timers stopped on replacement and Stop. | Custom authored views and an edit/compile/replace loop are feasible with current Java/Swing tools. | An installed Companion plugin system, a final extension API, cross-JVM plugin execution, sandboxing, or automatic cleanup of arbitrary Java work. |
| Zero-player setup experiment | Started an isolated NeoForge + TotalDebug dedicated server, placed a furnace/hopper/chest arrangement and advanced 650 ticks with native tick sprint. Wrong hopper orientation retained three ingots in the hopper; corrected orientation delivered three to the chest. A second corrected run matched. Player count stayed zero. | Real game machinery can provide a bounded test of a proposed arrangement without a Minecraft client. Structured commands and observations are sufficient for this small build/inspect/revise loop. | Companion direct-server transport. Control used vanilla RCON on loopback. This was not an ATM10 factory test or a benchmark for large modded setups. |
| Existing server execution pieces | 34 focused tests passed: server policy 3, manifest 1, payload 8, runner 22. | Existing execution, scheduling, encoding and lifecycle pieces are reusable. | A client-independent authenticated server connection. |
| Programmable-object branch | 30 focused tests passed: persistence/replacement 10, installation 8, editor controller 12. Tests compile real Java bundles. | Shared definition replacement, per-copy NBT preservation, retaining the previous implementation after a bad update, and rejecting a world change during compilation. | A completed port to stable or unrestricted dynamic registry additions. |
| Runtime-patching branch | Build failed before its selected tests ran. Historical `CompanionAppClient` references unavailable SCNet constants `RECOMMENDED_MAX_FRAME_SIZE` and `RECOMMENDED_MAX_STRING_LENGTH`. No repair was made during exploration. | There is integration drift to resolve before claiming this branch is ready to port. | Newly verified runtime patch behavior. Source was inspected, but these tests did not execute. |

The disposable server was stopped after the experiment. The connected ATM10 pack received read-only metadata queries; no user-world construction or modification was performed. Existing unrelated working-tree changes were preserved.

### A failure worth retaining

The first furnace fixture used incomplete block-entity NBT. It consumed fuel but had `CookTimeTotal: 0`, so the cooking counter advanced without producing output. Creating the block and filling it with ordinary inventory commands established the expected cooking duration and fixed the fixture.

This was a fixture-initialization error, not evidence of a furnace or inspector defect. A setup system must use appropriate construction and initialization paths. Copying fields is not enough to establish a realistic initial state.

The corrected tiny fixtures completed their 650-tick runs in roughly 0.11 to 0.20 wall-clock seconds including local command observation. This supports trying accelerated bounded experiments. It does not establish throughput or performance for an ATM10 server.

## Ideas developed from the evidence

### Installed mods as a connected catalog

A mod page could open its registered content, configuration and resources. Selecting a registered machine could lead to recipes, appearance and selected placed instances. Selecting a config entry could lead to known readers or code usages, then to observations before and after a supported change.

Keep the catalog useful without a world. Clearly distinguish the installed definition, the server's effective configuration and a live object's state. A source-backed usage link is useful even when a higher-level explanation has not been written.

A promising experience is a saved investigation that begins at a setting: identify affected machinery, observe a selected instance, make a deliberate change and compare the result. Mapping settings to behavior is a later interpretation task, not a promise of automatic causal understanding.

### Resources as editable appearances with provenance

The resource experiment supports a focused resource workbench: identify the effective model and textures, create a project override, preview it and export an appropriate resource pack. Another view could compare the appearance under two sets of overrides.

Reverse references could help answer what else an edit affects, initially for formats whose references we can actually resolve. Custom model loaders and shaders need explicit handling. Shader code, renderer state and compiled effects should retain their own preview/reload requirements instead of being treated as ordinary texture files.

### Direct server access and saved observation targets

The desired experience is desktop Companion connected directly to a dedicated server while the Minecraft client is closed. A graphical Companion is compatible with this goal.

Current server execution follows player login, player-owned sessions and the Minecraft play connection. Companion also relies on local files for its index/compiler. An independent server connection therefore needs its own identity, admission, transport and target selection; simply exposing the current loopback listener is insufficient.

The reusable executor already accepts a classloader, scheduler and result sink independently of a player. In the inspector prototype, `BlockInspectionCapture.capture` also accepts a level and request without a player. The surrounding request wrapper currently supplies player authority and delivery.

Useful experiences include dimension/position bookmarks, a small workspace of selected machines, comparison with a disposable test server, and bounded agent checks while nobody is logged in. Loaded-state limitations remain meaningful: connecting to a server does not make every chunk available automatically.

Remote class/source access should be a separate slice from typed inspection. The current server manifest compares archives and declarations; it does not provide the desktop with all remote bytecode or make remote filesystem paths locally readable.

### Authored extensions as reusable investigations

An authored reader could turn a discovery about one machine family into a reusable inspector section and MCP result. Later it could contribute a custom dashboard or a more specialized window.

The desktop experiment suggests a small publish-after-success workflow: compile a candidate revision, construct it, install it only when usable, and then release the previous revision's owned work. The test proves this for one explicit timer, not every possible resource an author can allocate.

Game readers and desktop presentations run in different JVMs. They should exchange bounded facts; a Swing panel cannot directly retain a live block entity. An initial extension that returns typed inspector information can prove the important boundary before a general custom-window API is designed.

A compelling agent task is to make a tool for a particular investigation, then leave its source editable in the project. The same tool could later become a personal dashboard, a reusable integration or an operation exposed through MCP. Standard inspector controls would keep ordinary extensions visually consistent.

### Testable construction plans and simulation

A proposed setup could include placements, orientation, settings, initial supplies, an execution horizon and expected observations. The agent could revise it and rerun the fixture, while the user can inspect each revision and the observed result.

The furnace proof suggests starting with a disposable real server for executing behavior. Companion can still perform recipe calculations and other explicit models, but calculated behavior and measured behavior should remain separate.

Useful future directions include testing a pack update against a saved setup, finding the smallest arrangement that reproduces a failure, comparing resource costs under controlled inputs, or producing a build plan with its test conditions attached. A test passing for 650 ticks is evidence for those conditions, not proof of indefinite stability.

### Agents that can inspect and build in the world

Give plans and observations a common spatial reference. An agent should be able to point to a block or connection in a proposed layout, inspect the corresponding live object after placement, and explain a mismatch. Images can supplement the structured state when appearance or geometry matters.

The experiment exercised a small structured build/observe/revise loop through commands. It did not exercise a complete graphical scene or general pathfinding/building agent. An initial product workflow could stage a small placement/configuration plan, show it for review, apply it and check a few explicit postconditions. Larger creative building can grow from the same inspectable plans.

### Programmable instruments and runtime experiments

The programmable-object code already separates a shared definition from per-copy NBT. That could support a diagnostic wand that remembers selected endpoints, a monitoring object tied to a saved observation, or a tool that references a construction plan.

Its current native hosts are pre-registered `debug_item` and `debug_block` variants linked by definition UUID. They are not arbitrary new registry IDs. Distinct recipe/tag identity needs a separate design when required.

A plugin should reuse lower compilation/bundle mechanics where appropriate, rather than pretending to be one of the sealed item/block behavior kinds. Windows, subscriptions and contributed operations have a different lifecycle.

Runtime patching can support advanced interventions or temporary measurement when normal APIs are insufficient. Restoring prior bytecode does not undo effects already produced in the world. It should remain an independently verified feature, not a prerequisite for ordinary authored integrations.

## Direct server access slice

The current ordering of directions is in the [vision's horizons](../VISION.md#horizons). This section describes a bounded first slice for when direct server access is selected.

Prove direct server inspection with the existing inspector: connect with zero players, choose a loaded block by dimension and coordinates, return the server-owned capture and refresh it. Keep this first slice read-only. Verify independent credentials, disconnect/reconnect, server restart, stale target rejection and unloaded targets. Begin with a local dedicated server, then explicitly test the remote-machine case without a shared filesystem.

The outcome should be useful without remote compilation, a new debugger, client rendering or a general plugin system. It removes the current dependence on a player/client and gives later tools and experiments an independent game target.

Then prove one authored machine-family reader against that connection: compile, apply, show its structured facts in the inspector and MCP, retain the previous version after a compilation error, and remove the contribution on Stop. That is a bounded test of extensibility with a real use case.

The broader resource editor, programmable tools, setup experiments and full custom-window plugin system remain valuable directions. These experiments help choose their boundaries; they do not make all of them prerequisites for the first slice.

## Local evidence and reproduction

Local experimental source and output are under `build/analysis/vision-experiments/`, which is ignored development material. The key results are recorded above so this document is useful without distributing that directory.

- `server_probe.py`, `server-results.json`, `initial-nbt-results.json`, `server.log`: isolated fixture commands, observations and server lifecycle. The runtime-specific connection file is local test data and must not be published.
- `ExtensionExperiment.java`, `plugin/extension-results.json`, `plugin/authored-resource-tool.png`: compiled extension and model-overlay proof.
- `live-probes.json`: resource, catalog and configuration query results from the installed pack. The first deeply nested catalog response was truncated at example child lists; a separate flat query verified the example identities. Counts used above were captured intact.

Focused test commands:

```text
# Stable checkout, Java 21
./gradlew.bat :mod:test --tests '*ServerScriptPolicyTest' --tests '*ServerScriptManifestTest' --tests '*ServerScriptPayloadTest' --tests '*ScriptRunnerTest'

# codex/programmable-debug-objects worktree, Java 21
./gradlew.bat :mod:test --tests '*DebugBehaviorSavedDataTest' --tests '*InstalledBehaviorTest' :companion:test --tests '*BehaviorControllerTest'
```

The separate programmable-object worktree has existing uncommitted work and predates parts of the current baseline. Successful targeted tests support selective reuse, not an automatic branch merge.
