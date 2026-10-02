# The game's messages registered by their owners

Step 3 of the cleanup after the systems migration ([SYSTEMS.md](SYSTEMS.md), "After the migration"). Written on 2026-10-02, revised the same day after a review by Codex. The first version made the server-script access a project owner. Codex showed that was more than needed: the compiler and the runs it feeds live for the application, so a project owner needed a subscription handed over at each switch, a counter per project and a guard against callbacks already running. It is now one class beside them. The review also found that a retired project keeps its connection; that is fixed centrally here.

`ProjectScope.listen` already registers most of a project's messages on the connection (#113). This step moves the rest out of `CompanionApplication`'s session listener, to the owners that handle them. The mod already registers its requests through one method (`CompanionAppClient.listenAuthenticated`), so this is Companion only.

## Not in this: a connection number

SYSTEMS.md planned to have `GameLocation` publish each connection's number and process, and have waiting requests compare against them, because "a quick reconnect between two fires is not seen as another connection". That race does not exist:

- **Sends are bound to one connection.** `connectionEstablished` hands the location `message -> connected.send(established, message)` (`CompanionApplication:613`). `CompanionSession.send(long, …)` refuses any later connection, under the session's own lock (`CompanionSession:214-218`).
- **Connect and disconnect are serialized.** `location().connected(…)` and `location().disconnected()` both run under `lifecycleLock` (`:613`, `:211`). `Signal.fire` runs its listeners synchronously, so the current project's owners see `connection() == null` at the disconnect, before a new connection can be established.
- **The transport keeps the order.** SCNet delivers a connection's messages and its disconnect before it starts the next connection. The mod sends through the connection it captured (`CompanionAppClient:474`) and drops relay chunks of an earlier one (`ClientRelay:79`).
- **A request is never lost in the gap.** It reads the location's connection, registers itself and sends. If a disconnect falls between those steps, the send goes through the old connection's binding and is refused, so the request fails at once. A request already sent is failed by the disconnect.
- **The process is already published** with the connection (`GameLocation.Link`).

This rests on `lifecycleLock` serializing the two calls. Step 6, which splits the game connection out of `CompanionApplication`, must keep them serialized, or compare connections then. SYSTEMS.md's contract is corrected to what the code does, and its row is removed.

## A project that stops being current loses the game

Found by the review. A switch retires the old project and removes its routes (`CompanionApplication:703-704`), then disconnects the game (`:713`). The disconnect reaches the location of the current project only (`:211`), which is none by then. The old project's location keeps its connection, and its change pipeline's and reloads' waiting requests are not failed; they wait until their timeout. Closing the project does not disconnect its location either (`ProjectScope:236`).

**Fix:** `makeCurrent` disconnects the location of the project that stops being current, under `lifecycleLock`, in the same step that removes its routes. Its owners hear the disconnect as at any other, and fail what waits. Its sends were already refused: the session's connection number changes at the disconnect.

## What moves

| Message | Today | After |
|---|---|---|
| `PREPARED_FILE`, pack catalog | `handlePackCatalog`, with its own `switching`, `current` and `isActive` checks (`:806-818`) | The scope's route, to `scope.catalog()` |
| `PREPARED_FILE`, runtime inventory and item icons | The application | Stays: the runtime binding is step 6; the item icons are the application's service |
| `PLAYING` | The scope's route to the location; the listener asks the server about scripts (`:226-229`) | The scope's route, and `ServerScriptAccess`' own route |
| `SERVER_SCRIPTS` | The listener checks the target and the request, and tells the compiler (`:256-264`) | `ServerScriptAccess`' route |
| `RELAY_FAILED` | The scope's route for changes and reloads; a switch in the listener for the server-scripts request, a script run and a stop (`:240-254`) | Each owner registers its own: the scope for changes and reloads, `ServerScriptAccess` for its request, `ExecutionRuns` for runs and stops |
| `DEBUG_TARGET` | The listener: the debugger's target, and the current location's process (`:371-383`) | The debugger's part stays with the application; the process goes through the scope's route to the location |
| `INSPECT_SUBJECT`, `FOCUS_WINDOW`, connecting, connected, disconnected, failed | The application | Stay: the application's own messages |

### `ServerScriptAccess`, beside the compiler and the runs

Today's server-script code moves out of `CompanionApplication` into one class in `script/`, which the application builds with the session, the compiler and the runs, as it builds `ScriptExecutionService` and `ExecutionRuns`. It keeps every behavior it has today:

- **It asks once per target.** The target is the world's identity for a singleplayer world, or a server with TotalDebug, as `requestServerScripts` decides (`:1206-1211`). The game repeats `PLAYING` after each handshake, and the same target asks nothing.
- **Another target** ends the runs on the server started for the old one (`executionRuns.serverSessionEnded()`). It tells the compiler "Waiting for the server", and asks with a new id from one counter that lives as long as the application, negative so that no script run's id is the same.
- **No target** tells the compiler `NO_SERVER`.
- **A send that fails** forgets the target and tells the compiler "Minecraft disconnected", so the next `PLAYING` asks again (`:1223-1226`).
- **The application tells it** when a connection is established, with what the game plays (`connectionEstablished`), and when the game disconnects. It forgets its target at both points. The compiler keeps setting "Minecraft disconnected" and cancelling what it compiles at a disconnect (`ScriptCompilationService.runtimeDisconnected`).
- **It registers its own routes on the session:** `PLAYING`, `SERVER_SCRIPTS`, and `RELAY_FAILED` for `SERVER_SCRIPTS_REQUEST`. An answer or refusal counts only for the request it waits for, and none waits once it has no target, after a failed send or after a disconnect. Today a refusal that arrives after the game left a world still reaches the compiler (`:246`).
- **During a switch it asks nothing**, as today's `switching` check ensures. The application gives it that check as a condition, the one place it reads application state.

`CompanionApplication` loses the three fields, `requestServerScripts`, and its server-script lines in the listener, `connectionEstablished` and `disconnected`.

### The rest

- **`RELAY_FAILED` by owner.** `ExecutionRuns` registers its own route for `RUN_SCRIPT` and `STOP_SCRIPT` on the session. The application's switch goes, and so do the listener's `relayFailed`, `serverScripts` and `playing` methods and their registrations in `CompanionSession`.
- **The pack catalog** reaches `scope.catalog()` through the scope's route, as the datapacks reach `GamePacks`.
  - The old project's routes stay while a switch saves and closes its views, until `makeCurrent(null)`, and `handlePackCatalog` drops a catalog in that time.
  - The route gives it to the old project instead. That is the project whose game sent it, still the current one. If the switch is cancelled because an editor could not be saved, that project keeps the catalog its game sent, where today it is lost.
- **`DEBUG_TARGET`** reaches the current location's process through the scope's route. The application keeps the debugger's part.

## Is this the right size?

- **Dropped:** the connection number, which would guard a race the serialized calls and the transport's order rule out. Also dropped: the project-owned server-script access, which needed a handover at each switch for consumers that live for the application.
- **Added:** one class that holds code moved from `CompanionApplication`, and a one-line central fix in `makeCurrent`.
- **No new mechanism.** Every route uses `MessageRoutes.on` or the scope's `listen`.
- **Left as it is:** the runtime inventory and the item icons' prepared files, and the debugger's target. They belong to application services that step 6 reorganizes.

## Finish line

1. **A switch while a reload waits** fails the reload at the switch, not at its timeout. The same holds for a change. Expected to fail on today's code. Uses the switch harness of `CompanionReconnectTest`.
2. **A refusal after leaving.** The game plays a world, its request waits, and the game goes to the menu. The request's late `RELAY_FAILED` leaves the compiler at `NO_SERVER`. Expected to fail on today's code.
3. **Server-script access**, through `ServerScriptAccess` with the session's real routes, messages posted as the game sends them, and a recording connection. This follows the blocked-handler pattern of `CompanionSessionRoutesTest`. These keep today's behavior:
   - one request per target;
   - a repeated `PLAYING` asks nothing;
   - an old answer changes nothing;
   - a refusal of the waiting request shows its reason;
   - another target ends the server runs;
   - a failed send asks again at the next `PLAYING`;
   - nothing is asked during a switch.
4. **A run's or stop's `RELAY_FAILED`**, delivered as a message through the session, reaches the run; `ExecutionRunsTest` today calls `relayFailed` directly.
5. **The pack catalog's prepared files** (preparing, ready, failed) reach the current project's catalog. During a switch they reach the old project until it stops being current, and the new one after.
6. **`DEBUG_TARGET`** sets the current location's process and the debugger's target.
7. **Startup with a project reopened** before the session exists receives its messages and asks the server once it is connected (`ApplicationNavigationTest`'s reopened-startup case extended).

`ScriptCompilationServiceTest` keeps its assertion that `runtimeDisconnected` sets "Minecraft disconnected". The change pipeline's and reloads' answer tests, `LiveRuntimeStartupTest` and `CompanionReconnectTest` are kept as they are.

## One PR, its commits

1. `makeCurrent` disconnecting the old project's location; finish line 1.
2. `ServerScriptAccess` and its routes, `ExecutionRuns`' route, the listener methods and `CompanionSession` registrations removed; finish lines 2 to 4 and 7.
3. The pack catalog and the game's process through the scope's routes; finish lines 5 and 6.
4. SYSTEMS.md: the connection contract of section 1 and section 6 as the code is; the row removed.
