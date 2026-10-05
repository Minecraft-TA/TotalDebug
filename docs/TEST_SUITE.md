# M2: a faster, steadier test suite

M2 on the roadmap ([ROADMAP.md](ROADMAP.md), side lane). Written on 2026-10-05 at `50aa2169` (A4 merged), from measurements of the current suite. [TEST_AUDIT.md](TEST_AUDIT.md) of 2026-09-21 is the starting point; much of it has landed since.

**Finish line:** no await in Companion's suite comes within half of its 5 s limit on this machine, over three runs of the whole suite; no test sleeps a fixed time to wait for work it can wait for; Companion's wall time is measured before and after.

## Since the audit

- **Windows on the desktop** (audit finding 1) are fixed (`bd886aed`, `9d090df0`): `@UiTest` and `UiTestScope` place every window offscreen and unfocusable with offscreen popups, a suite guard fails a test that shows a window outside a scope, and native focus and monitor-edge tests are `@RequiresDesktop`, run only by `desktopTest`.
- **Task split** (finding 5): `test` excludes `desktop`; `uiTest` and `desktopTest` exist.
- **The sidecar's twelve-second wait** (finding 3): `CompanionMcpSidecarTest` completes the held job itself; the case takes 4.4 s.
- **The index's JDK** (finding 2) is still built in full, and is now the largest cost by far.

## Measured on 2026-10-05

All five module suites, 2,396 cases, 4 min 52 s wall: Companion 1,729 cases and 269 s of suite time, mod 222 cases and 58 s, evaluation 355 and 19 s, storage and protocol under 4 s. Gradle runs the modules side by side, so Companion alone sets the wall time.

That run failed: two `ProjectTreeTest` cases timed out in `UiTestScope.await`, whose limit of 5 s holds for each await (`UiTestScope:180`). Both failed in the await for the index (`withWindow:91`), which waits for `READY` after the project opens. Alone, the suite passes; a loaded machine pushes that await past its limit, and CI can fail the same way.

Companion's suite, run alone with four variants of `RuntimeIndexService.addJdkClasses` (a temporary filter, not committed):

| JDK classes in the index | Suite time | Wall | Index suites* | `ProjectTreeTest` slowest case | Result |
|---|---:|---:|---:|---:|---|
| All modules (today), 27,837 classes | 215 s | 226 s | 63 s | 5.3 s | passes alone |
| `java.base`, 7,547 | 161 s | 168 s | 27 s | 3.5 s | passes |
| `java.base`'s `java/lang/` | 144 s | 156 s | 10 s | 3.3 s | passes |
| None | 166 s | 172 s | 9 s | (fails) | 9 failures: an index without classes is refused, so the project never becomes `READY` |

\* `ProjectTreeTest`, `LocalIndexTest`, `OfflineProjectIntegrationTest`, `RuntimeIndexRecoveryTest`, `RuntimeIndexServiceTest`.

No test needs a JDK class outside `java/lang/` through the service's index. Tests that build their own `ClassIndex` (the JDT, reference and completion fixtures) are not affected.

## 1. Tests that only need a project do not build its index

`RuntimeIndexService.buildSnapshot` adds every class of the running JVM's `jrt:/` to the index (`addJdkClasses`, `:540`). Two kinds of tests pay for it:

- **Tests where the index is incidental.** `ProjectTreeTest`'s mod archive holds only `pack.mcmeta` (`modJar`, `:438`), so its index has no class but the JDK's; without them the service refuses an empty index (`:472`) and the project never becomes `READY`. That, not a need for JDK classes, is why the run without JDK classes failed. These tests put one fixture class in the archive and seed the local cache before the project opens, with the helper that already does it for cache-loading tests (`RuntimeTestSources.writeLocalCache`). The project then loads its index instead of building it. No production change.
- **The index's own suites** (`LocalIndexTest`, `RuntimeIndexRecoveryTest`, `RuntimeIndexServiceTest`, `OfflineProjectIntegrationTest`) test building, so they build. Measured again once the first kind is done; if they still cost about 40 s, the service takes the JDK packages to index as one value captured when it is built, passed through `CompanionApplication`'s package-private constructor and the shared test factories, never a setting production reads. Not before the measurement says it pays.

**The index's JDK is labelled with the game's, but read from Companion's** (found in the review). `buildSnapshot` reads Companion's own `jrt:/` and records the source under `inventory.javaHome()` (`:356`, `:462`); a runtime cache is keyed by the game's inventory alone (`IndexIdentity:24`, loaded at `:574`). The mod launches Companion with the game's Java (`CompanionAppClient:580`), so in use the two agree; a Companion started elsewhere, as the IntelliJ run, can load an index of another JDK. **Change:** the JDK source is labelled with the JDK actually read, and a cache whose JDK differs from Companion's is rebuilt, on both loading paths.

## 2. Waiting for work, not for time

Companion's tests have 72 sleeps that run (Codex's inventory, 2026-10-05): 38 poll a condition, 21 assert that nothing happens within a time, 4 test a real delay, and 10 wait a fixed time for work or a queued step to finish. Only the last group is a defect: too short on a loaded machine, too long on an idle one.

**Proposed:** each of the 10 waits for what it is waiting for, by the operation's future, a test latch, or `UiTestScope.await` on the state it then asserts. No general idleness helper: owners queue work on private strands, and several tests hold every worker on purpose, where a wait for idle threads would never return.

The largest is `ProjectTreeTest.settle()`, 300 ms after each of 18 steps; `assertReveals` (`:423`) settles after a reveal whose future has already completed, eight times in one case, a 2.4 s floor without any index. Its callers wait for the state they assert instead.

The 21 waits for "nothing happened" stay: proving an absence needs a time or a fake clock, which the code under test does not take.
## Not in M2

- **The mod's connection tests** (`CompanionAutomaticConnectionTest` 19 s, `ScriptRunnerTest` 22 s): they sleep to show nothing reconnects within a timeout. The mod suite runs beside Companion's and ends well before it; it does not lengthen the build.
- **The generated matrix** in `ScriptBytecodeTransformerTest` (10.5 s, evaluation, also beside Companion).
- **Tests that start JVMs** (`SearchEverywherePopupProcessTest`, `CompanionRenderingDefaultsTest`): they test startup and need a fresh JVM.
- **Parallel test execution** inside Companion: Swing, theme and global configuration state are shared; not before the suite is steady.

## PRs

1. The tests where the index is incidental seed their cache; the 10 waits for work wait for it; the JDK's label and the cache check. Then measured, three runs of the whole suite, with each await's duration logged for the cases near a limit.
2. The JDK packages captured by the service for its own suites, only if the measurement after PR 1 shows they still cost about 40 s.

[TEST_AUDIT.md](TEST_AUDIT.md) gets a line at its top pointing here, and its broken link to `OffscreenPopupFactory` (moved to `testui/`) is fixed.
