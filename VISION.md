# TotalDebug product vision

Recorded from the product discussion on 2026-09-02 and expanded on 2026-09-23 and 2026-09-26. This document covers TotalDebug and Companion together.

## Status

This is a living collection of product direction and exploratory ideas. Features below are not an implementation plan or a promise for the next release. Scope, ordering, feasibility and technical designs still need separate decisions. Recording an idea here does not settle its architecture.

The existing debugger, evaluator, source tools, and scripting remain valuable parts of the product. This vision broadens what they help users investigate.

## Purpose

Make an exact Minecraft instance understandable, inspectable, and changeable without requiring a separate development environment for every mod.

Companion should become a workbench for understanding and changing Minecraft, with an IDE inside it. Its main experience should offer technical, user-facing information about the game. Source code remains available alongside objects, resources, configuration, recipes and observed behavior.

Users should be able to begin with a question or something they can see, follow the evidence, experiment with a change, and keep the useful result.

## Audience

The core idea is to inspect, modify, customize and understand all of Minecraft and its mods freely.

The primary user for now is the author: a very technical player who is fluent in code. TotalDebug should serve that user first. No view should hide the path to the underlying objects and source.

Higher-level layers for other technical players come later. Curated integrations, practical answers and guided workflows should build on the same facts and operations rather than replace them.

## Product principles

- Start from the installed pack and its effective state. Generic documentation is useful context, but versions, configuration, resource overrides, and runtime changes can alter the answer.
- Let users begin with a thing, not necessarily a class name. An item, placed machine, entity, texture, recipe, or config entry can be an entry point.
- Connect related information. Inspection, source navigation, scripts, and modification should lead into one another.
- Preserve the distinction between live information, captured information, and inferred explanations. Show what an answer is based on and what remains unknown.
- Make useful investigations repeatable. A successful experiment can become a saved tool, an investigation, or a check.
- Make changes explicit. Show their target and scope, distinguish temporary changes from persistent ones, and support undo where it is genuinely possible.
- Keep the core useful without AI. Agents can build on the same facts and operations available to people; basic inspection should remain useful on its own.

## 1. Projects and connections

### Idea

Selectable projects give different Minecraft environments their own context across game sessions and pack updates. Opening a project and connecting to a running game are separate user intentions.

A project can use local or captured pack information without starting Minecraft. A live connection supplies the selected runtime's current information and applicable operations.

### Experience to preserve and extend

- A named or recent-project chooser, with per-project browsing state and working material.
- Scripts, investigations, bookmarks, notes, and modifications associated with the project.
- Opening Companion from Minecraft or initiating a connection from Companion.
- An explicit connection or reconnect action, with a clear selected target.
- Offline exploration and preparation without starting Minecraft.
- Keeping a project's identity while the underlying pack changes.

### Questions to preserve

- How should related client, server, and world contexts appear within a project?
- What should be shared across projects, and what should stay local to one instance?
- How much historical information should a project retain?

An offline project is a view of captured information, not proof of the current game state.

### Direct server access without a Minecraft client

A user should be able to connect Companion directly to a running Minecraft server without opening or joining through a Minecraft client. Companion's desktop UI can remain open. This direct connection is the primary intent behind the user's term "headless".

A dedicated server should be an inspectable target in its own right. Saved dimension/position bookmarks could open machines or groups of machines without a player avatar. External agents could use the same server inspection through MCP. Running Companion services without their own desktop UI is an additional possibility, not a prerequisite for this goal.

Keep three experiences distinct: browsing a saved project offline, using a live server without a Minecraft client, and viewing client-specific state such as rendering. Direct server access should support the applicable inspection, execution and extension work. Features that require a client or graphics context should state that requirement.

The placement of services, connection protocol, access control, server platform support and distribution of pack metadata remain open design questions. This goal does not assume that the current client-mediated connection already provides direct server access.

## 2. Reusable scripts and plugins as a toolbox

### Idea

Grow scripting from saved executions into reusable capabilities. A useful operation should be callable from scripts, Evaluate Everywhere, and other relevant parts of Companion.

Examples include taking screenshots, moving a camera, scanning for blocks, inspecting a machine, and collecting render diagnostics.

### Possibilities

- Reusable functions for composition and named actions for direct use.
- General-purpose tools alongside pack-specific or mod-specific tools.
- A path from an evaluator experiment to a saved reusable tool.
- Tools accessible through an evaluator, a script, an object's actions, or a simple UI entry point.
- Longer workflows involving several steps, waiting, progress, cancellation, and cleanup.
- Sharing useful collections without requiring every niche feature to become built-in functionality.

The aim is a personal toolbox with a short path from an experiment to something reusable. A packaging format or distribution system has not been chosen.

### Author extensions inside TotalDebug

Users and agents should be able to write TotalDebug plugins in the workbench itself, compile them, test them against the selected game and run updated versions during the same authoring session. A plugin could add custom windows, inspection information, actions or tools that interact with the game.

Mod integrations should also be authorable this way. For example, a user could investigate a machine's side configuration, write a reader for that mod, add a small machine panel and reuse it throughout the pack. General integrations can still ship with TotalDebug. A specialized integration should also be possible as a user-authored plugin rather than requiring every addition to be implemented in the core repository.

Desired capabilities include:

- Custom Companion windows or panels that fit the existing UI.
- Access to applicable game inspection and modification operations.
- Reusable code, assets and mod-specific knowledge.
- An edit, compile, test and run loop with useful diagnostics.
- Reuse of a plugin's operations through UI, scripts and MCP where appropriate.
- Clear ownership of windows, listeners, running work and other resources when a plugin is stopped or replaced.

The relationship between ordinary scripts, plugins and programmable content still needs design work. Shared authoring and packaging may be useful, but this document does not declare them to be one runtime kind. Plugin APIs, dependency handling, client/server placement, replacement semantics and distribution remain undecided.

A useful path could be investigation to an authored reader, then to a reusable inspector section, monitoring window or agent tool. A programmable instrument could provide another way to select its targets in the game. Ordinary extensions should reuse the workbench's presentation controls; custom windows remain available when an investigation needs a different interface.

## 3. Inspect the whole pack

### Idea

Treat each installed mod as an inspectable subject with an identity and version, dependencies, configuration, resources, registered content and potentially matching upstream source. Its page should connect those things in the context of the selected pack and runtime.

An item or machine should have an explorable page that connects its relevant information. The same idea applies to content across the entire game, including vanilla content and resources supplied or overridden by packs. Mod ownership is one way to navigate; it should not be a prerequisite for inspection.

### Possible inspection subjects

- Installed mods and their versions, dependencies, effective configuration, registered blocks, items and entity types, resources and source provenance.
- Items, blocks, entities, and particular objects in the running world.
- Names, registry identities, tags, recipes, and relationships to other content.
- Resource packs, their contents and priority, models, textures, resource paths, overrides and rendered previews.
- Configuration entries, their declared values, and their effective runtime values.
- Relevant Java classes and members, including version-matched original source when available.
- Shader packs, shaders, their settings and the resources or rendering stages relevant to a visible result.

### User experience

Users could follow a chain such as item to recipe to machine to configuration to implementation, or start from a visible object in Minecraft and inspect it in Companion.

A mod's content browser could connect definitions to selected live instances. A resource view could explain the winning pack, show dependencies and identify affected appearances. Stored configuration, loaded configuration and effective behavior need separate treatment when their availability or application differs.

The definition of a machine and the state of a particular placed machine are different subjects. "What can this machine do?" and "Why is this one idle?" should both be useful questions.

### Answer practical questions first

The normal inspection view should help answer questions such as:

- Can this machine be powered, and which kind of power does it use?
- Does it store fluids, which fluids are present, and how much space remains?
- Can items or fluids be inserted, and through which sides?
- Which sides allow extraction?
- Does the machine automatically push or pull, and is that configured behavior enabled?
- Which setting, resource or implementation controls the behavior I am seeing?

Present understandable facts and actions before Java implementation details. Existing source navigation remains the way to investigate further. A library used internally by a machine should not replace that machine's actual mod identity in the UI.

Common capabilities provide broad storage information. Framework-specific knowledge can explain configured roles and automatic behavior. Keep handler exposure, transfer permission, configured automation and observed transfers distinct. A simulation can answer whether a particular transfer would work in a particular state; that alone does not establish a permanent input/output role.

Matching GitHub source can provide comments and intent. It remains distinguishable from the installed or modified runtime implementation.

## 4. A living pack encyclopedia

### Idea

Build useful, repeatable information pages from facts available in the installed pack. Machine documentation is a motivating example: supported inputs and outputs, recipes, energy behavior, configuration, and operating conditions.

### Evidence before explanation

Keep these kinds of information distinguishable:

- Declared facts from registries, recipes, tags, configuration, and resources.
- Behavior established from the relevant implementation.
- Observations from a particular runtime state or controlled experiment.
- Explanations inferred from that evidence.

Do not assume arbitrary Java behavior can be fully summarized automatically. For example, exposing an energy interface alone does not establish the conditions or amount of energy consumption. Unknown or conditional behavior should remain visible as such.

AI and investigation skills may later help explain complicated behavior or fill gaps. They should work from evidence rather than replace it.

### Possibilities

- Factual pages that are useful before any narrative is generated.
- Answers specific to the installed mod versions and effective configuration.
- Links from claims to their source, declared data, or observation.
- Explanations of absence or failure, such as unavailable recipes and rejected inputs.
- Shareable investigations that retain the pack context behind an answer.

## 5. Runtime experimentation and persistent changes

### Idea

Expand from inspection to controlled experimentation with the running game. Method changes and class modification belong alongside changes to resources, configuration, recipes, and other supported targets.

The ambition is that everything users can inspect is also a candidate for an appropriate modification workflow: code, configuration, registered content, live objects, textures, models, shaders and resource packs. Some changes can apply live; others require reload, restart or an exported artifact. The workbench should make that boundary understandable.

### Possibilities

- Change behavior while investigating it and observe the effect.
- Edit a texture, inspect its use, and export the result into a resource pack.
- Experiment with supported configuration changes and refresh the affected behavior.
- Explore shader and rendering changes with visible feedback.
- Keep track of active experiments and compare them with their original state.
- Disable or undo reversible changes.
- Keep useful changes as project overrides or export them in an appropriate durable form, such as a resource pack, datapack, reusable script, or code patch.

Project-owned changes should not require silently rewriting original mod archives.

### Edit what the subject page shows

The page that shows a block, entity or stack should also be where its data is changed. Whatever is shown there should be something the user can edit, where the target allows it.

- **Blocks:** block state properties such as facing or lit, the block entity's saved data, inventory contents, stored fluids and energy.
- **Entities:** saved data, health, effects, attributes and position.
- **Stacks:** count, components such as name, enchantments, damage and custom data, and the contents of containers held as components.
- **Editing in place:** the facts already on the page become the editors. A slot cell accepts an item picked from the catalog or dragged from another page. A bar takes a number, and a data tree row takes a typed value. A reader that can write a value offers the setter alongside the fact, so mod-specific data becomes editable the same way it becomes readable.

A change is written where the game keeps the authoritative copy, usually the server. The game then reads the object back, so the page shows what the object actually accepted. Values a mod normalised, clamped or ignored are shown as such rather than assumed.

The value that was replaced is kept, so the change can be undone. Such a change belongs to the world, not the pack, and is recorded as such.

A stack is a special case. A stack page shows a copy of the stack as it was when selected, so an edit needs a destination:
- the slot it came from, if it is still there
- the player's hand
- a new stack given to the player

Loading saved data into a live object does not always refresh what a mod caches outside that data. When a block entity ignores the new data, recreating it can be the stronger option; it should be stated, not silent.

Useful companions to editing:
- copying the object as an equivalent command (`/give`, `/setblock`, `/data`)
- saving a stack, block or entity as a preset that can be applied again, for example as the starting state of a test
- comparing an object's data before and after an experiment

Multiplayer editing is limited to operators.

### Important distinction

Changing a config file is not necessarily the same as changing the effective game behavior. A value may have influenced objects, caches, or resources created earlier. A useful editor would show what is stored, what is currently effective, and what must happen for a change to apply.

Likewise, restoring code does not necessarily undo effects that code already had on the world.

### Bring existing experimental work into the current product

Runtime class modification and programmable items remain part of this direction. Their existing experimental work still needs to be reviewed and ported into the current TotalDebug and Companion baseline.

Runtime modification should connect an inspected implementation to an editable change and an observable result. Programmable items should connect authored behavior and assets to usable objects in the game, with a route from the object back to its definition in Companion.

Preserve the broader creation ideas associated with programmable items: reusable helpers, ordinary folders and assets, client/server behavior, and later blocks, effects or custom interfaces where supported. The intended loop is to author, compile, try in game, inspect and refine. The port and the later expansion should be scoped separately.

These are existing lines of exploration, not features that this vision declares merged or release-ready.

## 6. Simulation and connected setups

### Idea

An agent should eventually be able to plan an entire connected setup using the actual pack's machines, recipes, configuration and connection rules. Users could compare alternatives, test a proposed arrangement and understand why it succeeds or fails before building it in their world.

A setup includes more than a list of blocks. Placement, orientation, side configuration, transport, input resources and operating conditions can determine whether the whole arrangement works.

### Possibilities

- Plan a production chain or connected machine layout through MCP.
- Inspect the available machines and relevant configuration before choosing a design.
- Represent a proposed setup so a person can inspect and revise it.
- Run a bounded experiment, inspect the resulting state and identify missing inputs, blocked connections or other observed failures.
- Compare layouts, resource requirements or measured behavior under stated conditions.
- Turn a useful result into a repeatable test, saved setup or proposed in-game build.

One candidate artifact is a testable construction plan: placements, orientations, connection settings, initial supplies, a run duration and expected observations. An agent could compare revisions of the plan, run a small fixture and carry the successful arrangement into a reviewed build. The same fixture could detect behavior changes after a pack update.

### Possible execution approaches

Simulation might use a temporary or synthetic world or dimension that executes actual mod behavior. Parts might run in Companion using available recipes, models or explicit integrations. A combination may be useful.

These are alternatives to investigate, not an architecture decision. A temporary dimension is not automatically isolated from the rest of a server, and calculations in Companion do not automatically reproduce arbitrary mod code. State which behavior was executed, modeled, estimated or left unsupported, and the conditions and duration of the experiment.

Questions remain about world setup, tick execution, boundaries to the real world, client-only behavior, cleanup, reproducibility and the cost of large setups. The immediate inspection work should provide useful evidence without requiring a general simulation engine first.

## 7. Agents that can view, inspect and build

### Idea

Give an external agent, including one connected through MCP, a useful way to understand a scene, inspect its contents and carry out construction or modification in the game. The user should be able to review what the agent is referring to and what it proposes to do.

### Possibilities

- Obtain relevant views or renders together with structured object identities, locations and state.
- Select an object or region and follow its relationships to nearby machines, inventories, connections, resources and implementation.
- Inspect enough spatial context to plan placements, orientations and connected layouts.
- Present a proposed build or edit in a form the user can inspect, potentially with an in-game preview.
- Apply a selected plan, inspect the actual result and revise it when the observed behavior differs.
- Save reusable tools, integrations, checks and setup descriptions created during the investigation.

A visual observation and structured runtime facts should support one another. Observed world state, a proposed plan, a simulation result and an applied build should remain distinguishable. The granularity of actions, edit lifecycle, recovery and undo scope still need design work.

The agent should be able to use the workbench's inspection and action capabilities without requiring a separate implementation for each interface. Plugins authored in TotalDebug could extend those capabilities with pack-specific knowledge and custom interaction tools.

## 8. A workbench that keeps its arrangement

### Idea

Investigations use many pages at once:
- a machine's page next to its source
- a configuration table beside the game
- live values from several machines watched together

Companion should let users arrange that work the way they need it and return to it later. Its arrangement should survive a restart.

### Detachable windows and docking

- **Detaching:** any tab can move into its own window, for example a subject page on a second monitor beside the game, and be dragged back into the main window.
- **Docking:** tool views such as the project tree, search results, the debugger, Changes and logs dock to the window's edges, as in IntelliJ, and can be collapsed, resized or moved.
- **Splits:** editors and pages split side by side or above one another, so a page and its source, or two machines, can be compared.
- **Layouts for kinds of work:** a named arrangement per kind of work, such as debugging, pack editing or watching a setup, can be switched in one step.

### Pinning

- **Pinned tabs:** a pinned tab stays open. Navigation opens new pages beside it instead of replacing it, and closing all tabs leaves it.
- **Pinned windows:** a subject page can be pinned as a small window that stays on top, even over the game in windowed mode.
- **Pinned facts:** single facts can be pinned from any page into one watch board: the energy of one machine, the contents of a chest, a value from a script. Each keeps its link back to its subject and updates live, so several machines can be watched without keeping their pages open.

### Restoring the session

Restarting Companion or switching projects should not lose the workspace. For each project, Companion restores:
- open tabs, their order and splits
- detached windows and their positions
- what each page was showing: selected tab within the page, scroll position, filters and expanded sections

Script edits that were not saved survive a crash.

A page whose subject cannot be resolved yet reopens in a waiting state. This covers a block in an unloaded chunk, a world that is not open, and a game that is not running. The page names what it is waiting for and reads its subject once it is available.

A stack page shows a copy the game kept only in memory. It reopens with the data captured at selection, marked as captured, not as the current stack.

### Questions to preserve

- Which state belongs to the project, and which to the user across projects?
- How are pages from a previous pack version reopened after an update?
- Should pinned facts also be available to scripts and MCP as named watches?

## 9. The game as a second view

### Idea

Companion's desktop window is one view. The game itself is another. Information and selections should cross between them, so a user can stay in the game while using what Companion knows, and see in the world what Companion is referring to.

### Possibilities

- **Overlay of pinned facts:** pinned facts can be drawn in the game, either in a small panel or as labels floating at their blocks, such as the energy stored in each machine of a setup. A pinned overlay stays readable while playing and can be toggled with a key.
- **Highlighting from Companion:** selecting a block, entity or search result in Companion outlines it in the world, through walls if needed. A list of results, such as every block of a kind or every machine without power, can be shown as markers and followed one by one.
- **Faces and connections:** the side information from the subject page can be painted onto the block's faces in the world: which faces accept or extract, and which are connected to pipes or cables. Configuration becomes checkable at a glance.
- **Drawing from scripts:** scripts and plugins can draw boxes, lines, labels and areas in the world, like Minecraft's debug renderers. A scan for blocks can then show its results where they are, and an authored tool can present spatial facts without a custom window.
- **A quick look without switching:** holding the inspect key shows a short summary of the subject in the game: its name, mod and key facts. One more press opens the full page in Companion. This helps users with one screen.
- **Previews:** a proposed structure or edit is shown as a ghost in the world before it is applied, as described for agents and setups.
- **Uses of a resource:** a texture or model selected in Companion can be located in the world, on every block that uses it.

Overlays belong to the client and must stay cheap to draw. Each should say what it shows and when it was read. A value drawn in the world is subject to the same live, captured and inferred distinction as one shown in Companion.

## 10. Connected extensions discussed

These ideas emerged while exploring the vision. They are candidates, not additional committed scope.

### Saved investigations

Keep a question, its inspected targets, executed code, relevant results, and conclusions together. This gives useful work a home beyond a script file or transient log.

### Before-and-after comparisons

Compare behavior, rendering, recipes, or configuration before and after an experiment or pack update. Separate a change in the pack from a change in the observed world state.

### Project history across updates

Explain which mods, resources, recipes, or settings changed, and help users assess whether saved tools and modifications still apply.

### "Why?" actions

Offer explanations near the thing being inspected. Some answers need no AI: a disabled setting, resource override, missing input, or redstone condition may already explain the state.

### Turn discoveries into checks

Save a repeatable investigation as a check that can detect a regression after an update.

### Search the world

Search Everywhere over the loaded world, not only definitions: every placed block of a kind, every entity of a type, and every inventory holding an item. "Where did my diamonds go?" has an answer. Results open the subject page, and the overlay can highlight them.

### Debug one object

Start the debugger from a subject page. A breakpoint can be limited to the inspected block entity or entity, so "stop when this machine ticks" or "stop when this machine rejects an item" pauses only for that object, not for every instance of its class.

### Performance by subject

Measure tick time per block entity, entity, mod and chunk, as profilers like Spark do, but lead from each hotspot to its subject page, its source and its configuration. "Why is the server slow?" ends on the machine responsible.

### Recording over time

Record facts over time and show them as graphs: energy, throughput, fill levels, tick time. A recording can be replayed next to the source that produced it, and compared before and after a change. This is the basis for live values shown in source code.

### Pack health

Checks that find problems a pack maker would want to know about before players do:
- missing textures and models
- recipes that can never be crafted, or conflict with each other
- conflicting tags
- duplicate materials across mods
- missing translations
- settings with no effect
- key conflicts

Each finding links to what causes it and, where possible, to the edit that fixes it.

### Events and network traffic

Show which listeners handle an event, in which order and from which mod, including which one cancelled it. Show the packets a subject causes and what they carry. Both answer "why did this not happen?" where the cause is not in the subject's own code.

### Saves offline

Browse and edit a world's saved data without the game: `level.dat`, player data, region files and their block entities. Worlds can then be repaired or prepared while the game is closed.

### Share an investigation

Export a subject, investigation or edit as a bundle that opens in another person's Companion. It keeps the pack context behind it and says where the other pack differs.

## 11. Embedded assistant, later

An integrated assistant could eventually use the same inspection and action capabilities to explain behavior, plan setups, calculate recipes, visualize ideas, or build structures.

Embedding an assistant UI inside Companion remains an optional later direction. External agents using MCP, including the inspection, authoring and building workflows above, do not depend on it. No technology or release scope for an embedded assistant has been selected.

## Horizons

The agreed order of work, with what blocks what and what can run at the same time, is in [docs/ROADMAP.md](docs/ROADMAP.md). The horizons below are the direction it follows.

This ordering is the current proposal. It stays open to revision while ideas are still being collected, and each item still needs its own design decision when selected.

The ordering favors work that lets the primary user build the rest themselves. A small authored reader for a real question comes before a large built-in model designed up front.

### Now: authorable inspection and tools

Extend the existing scripting, compiler and server execution until an authored tool can target the thing the user is looking at, return structured facts, and be saved and run again. Companion shows those facts in a generic view with links to objects and source.

The core ships few readers. Mod-specific readers are written when a real investigation needs them, and the inspection model grows from what those readers require. This builds on the most mature part of the current baseline and serves sections 2 and 3 together.

### Next

- **Modification workflows.** Port runtime class patching once its integration drift is repaired. Add resource and configuration overrides with preview and export. Depends on inspection identifying what a change targets.
- **Agent access.** Expose authored tools and inspections through MCP. Depends on tools returning structured facts.
- **Direct server access.** Run the same tools and inspections against a dedicated server without a Minecraft client. Depends on the tools existing independently of a player session.
- **Editing world data from the subject page.** Blocks, entities and stacks, written by the game and read back. Depends on the subject page and the change record.
- **Workspace continuity.** Restoring the session first, then pinned tabs and facts, then detachable windows and docking. Restoring the session is small and is felt on every restart.

### Later

- The game as a second view: overlays, highlighting from Companion, and drawing from scripts.
- Searching the world, debugging one object, performance by subject, recording over time, and pack health checks.

- The living pack encyclopedia, built from accumulated readers and declared data.
- A higher-level layer for other technical players: curated integrations and practical answers first.
- Connected setups and simulation.
- Agents that inspect and build in the world.
- The embedded assistant.

A friction log kept while answering real pack questions with the current scripts can confirm or reorder "Now". Recurring pain points are better evidence than the order of this document.

## How the ideas connect

A project gives the work continuity, and a workspace that keeps its arrangement lets it resume where it stopped. Inspection makes its mods, objects and resources understandable. Reusable tools and plugins turn discoveries into capabilities. Runtime changes and programmable content let users experiment and create. Direct server access makes applicable work available without a player client. Simulation can later help test connected plans before they are applied.

One possible experience is to inspect a machine, understand its resource and side requirements, add missing mod-specific knowledge as a plugin, plan a connected setup with an agent, test the plan in a suitable environment, build it and inspect the result. The same work should also be useful when a person performs only one of those steps.

## Current baseline and future scope

The [README](README.md) and [usage documentation](docs/USAGE.md) describe the current product. Project selection, offline browsing and reconnect are already part of the baseline; the earlier proposal that deferred them is no longer the current plan.

Related experimental work exists on `claude/world-inspection`, `codex/world-inspector-prototype`, `codex/runtime-class-patching` and `codex/programmable-debug-objects`. The creation branch also contains a more detailed `docs/CREATION_VISION.md`. These are one-shot experiments for collecting ideas. They have not been refined, tested or designed as the intended architecture, and none of them is a chosen design. They are reference material for future work, not an instruction to merge them.

No new implementation is requested by this document update. Choose a bounded slice when a discussion becomes an implementation task. Headless deployment, simulation architecture, world-building operations and plugin lifecycle deserve their own designs when selected. Preserve the overall direction without treating every possibility as an immediate dependency.

Project terms used here are recorded in [CONTEXT.md](CONTEXT.md). The [exploration and experiment results](docs/VISION_EXPERIMENTS.md) distinguish measured proofs from the larger ideas they suggest.
