# Test audit, 21 September 2026

What landed since and what M2 does next: [TEST_SUITE.md](TEST_SUITE.md).

The first cleanup should target desktop interference and oversized fixtures. Test count alone is a poor guide: 1,265 of the 1,511 reported module tests take less than 100 ms each. Three Companion indexing suites contain 29 tests but account for 134.33 seconds, or 55% of Companion's reported execution time.

This is an investigation. No production code, test cases, or Gradle task definitions were changed.

## Baseline and scope

The baseline comes from the module JUnit XML reports written on 21 September, before this investigation's filtered runs replaced Companion's current reports.

| Module | Reported cases | Suite time |
| --- | ---: | ---: |
| Companion | 1,017 | 244.93 s |
| Evaluation | 293 | 23.28 s |
| Mod | 158 | 26.35 s |
| Protocol | 30 | 0.49 s |
| Storage | 13 | 1.18 s |
| Total | 1,511 | 296.22 s |

All baseline module reports recorded zero failures and zero skips. These are summed JUnit suite durations, not a newly measured full-build wall time. Gradle runs modules in parallel, while each test task uses one fork. Compilation, task setup, and other verification add costs outside these numbers.

The older `companion/build/test-results/tab-slice` reports were excluded. Build-logic functional reports contain another 12 cases taking 18.02 seconds, but date from 17 September. The mod packaging report contains one further case. Root `check` also runs packaging and build-logic checks; it is broader than the five module test tasks.

Across module test cases, 44 cases take at least one second and account for 199.29 seconds. The remaining 1,467 cases account for 94.74 seconds. Case and suite totals differ because suite timing includes additional overhead.

## Findings

### 1. Ordinary tests can show windows on the working desktop

A temporary Java agent observed an actual `COMPONENT_SHOWN` event during `StatusInteractionTest.anInactiveHistoryPanelDoesNotReadNewEvents`:

```text
bounds=java.awt.Rectangle[x=70,y=80,width=420,height=400]
intersectsScreen=true autoRequestFocus=false focusable=true
```

The six selected JUnit tests passed. The separate audit assertion rejected the onscreen event. Disabling automatic focus does not make a window offscreen.

Source inspection identifies several additional routes:

| Test | Behavior |
| --- | --- |
| [StatusInteractionTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/ui/components/global/StatusInteractionTest.java) | Shows frames at `(70,80)`, `(80,90)`, and real monitor edges. Also accesses the system clipboard. |
| [ApplicationNavigationTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/ApplicationNavigationTest.java) | Shows a main window and explicitly requests window and editor focus. |
| [NotificationPresentationTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/ui/components/global/NotificationPresentationTest.java) | Shows a 700 by 400 frame without setting an offscreen location or disabling focus. The test named `...NeverTakeFocus` does not assert actual focus ownership. |
| [DebuggerFramesPaneTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/ui/views/debugger/DebuggerFramesPaneTest.java) | Shows a 500 by 300 frame at its default location to exercise a context menu. |
| [BreakpointsWindowTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/ui/views/debugger/BreakpointsWindowTest.java) | Constructs a dialog with a null owner and shows it in three tests. The production dialog centers itself relative to its owner. |

Other tests already place owners at `(-20000,-20000)` and disable focus. Examples include `EditorTabsTest`, `UsagesViewPanelTest`, and `ExpressionCompletionSupportUiTest`. [OffscreenPopupFactory](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/testui/OffscreenPopupFactory.java) also exists, but there is no suite-wide window isolation rule. Offscreen owner placement alone does not guarantee popup isolation when popup code adjusts positions to screen bounds.

Recommendation: use a shared fixture that configures location and focus before showing a window, and disposes it on the EDT. Add a guard that detects onscreen windows, including transient popups. A teardown-only check can miss windows shown and disposed inside one test. Keep genuine OS focus and monitor-edge tests in an explicit desktop task on an isolated desktop. Their behavior cannot be validated by simply disabling focus or moving everything offscreen.

### 2. Small indexing tests repeatedly build a full JDK index

| Suite | Cases | Baseline time |
| --- | ---: | ---: |
| LocalIndexTest | 11 | 51.41 s |
| OfflineProjectIntegrationTest | 9 | 42.87 s |
| RuntimeIndexRecoveryTest | 9 | 40.05 s |
| RuntimeIndexServiceTest | 10 | 9.54 s |

[RuntimeIndexService.buildSnapshot](../companion/src/main/java/com/github/minecraft_ta/totalDebugCompanion/runtime/RuntimeIndexService.java) always calls `addJdkClasses`. That walks every module in `jrt:/`, reads class bytes, and includes them in native index construction, serialization, and validation.

This happens even when [RuntimeIndexRecoveryTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/runtime/RuntimeIndexRecoveryTest.java) only needs to distinguish `CurrentType` from `CachedType`. Its five damage variants each run both restore and accept paths, performing ten full rebuilds across five reported cases.

A fresh run of one `LocalIndexTest` case and both `rebuildsAfterIndexedJarIsRemoved` variants passed. Existing `RuntimePhase` instrumentation reported:

| Phase | Local fallback | Recovery A | Recovery B |
| --- | ---: | ---: | ---: |
| JDK inputs | 571 ms | 144 ms | 117 ms |
| Native build | 1,356 ms | 1,287 ms | 1,530 ms |
| Cache publication | 625 ms | 530 ms | 508 ms |
| Whole index request | 2,623 ms | 1,986 ms | 2,178 ms |

Publication includes save and validation, so those nested spans must not be added again. The three JUnit cases took 7.81 seconds including their other work; the wrapper invocation took 20 seconds including build work.

Recommendation: introduce a narrow input-provider seam so service lifecycle and recovery tests use a small class corpus with the real native index and real cache files. Retain dedicated full-JDK integration coverage. Share immutable fixture bytes where useful; do not share mutable live indices across corruption and cancellation cases. This is the largest likely runtime improvement, but its final savings have not yet been measured.

### 3. A few tests deliberately spend seconds waiting

[CompanionMcpSidecarTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/mcp/CompanionMcpSidecarTest.java) takes 16.34 seconds. It submits an unfinished job with `wait_ms:12000`, verifies a concurrent status response, and then waits for the original request to time out.

Recommendation: after observing the concurrent status response, explicitly complete the held job. Preserve wait-expiry coverage separately at the service boundary. This retains the concurrency assertion without paying twelve seconds for it.

[EvaluationSemanticsIntegrationTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/debugger/EvaluationSemanticsIntegrationTest.java) includes a 5,200 ms action and a 1,200 ms action. Some delay is intentional coverage of real debugger timeout behavior. Keep representative end-to-end timeout checks; review whether the timeout policy can be tested with controlled completion elsewhere. Blindly shortening every timeout would weaken these tests or make them flaky.

[OfflineProjectIntegrationTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/runtime/OfflineProjectIntegrationTest.java) also captures theme screenshots inside ordinary tests, sleeping 300 ms per theme. The image files are written without an image comparison assertion. Move routine screenshot generation to the existing capture workflow while preserving behavior assertions.

### 4. Test count includes a substantial generated matrix

[ScriptBytecodeTransformerTest](../evaluation/src/test/java/com/github/minecraft_ta/totaldebug/evaluation/ScriptBytecodeTransformerTest.java) contains 257 reported cases taking 19.34 seconds. Of those, 160 are deterministic generated constructor trees taking 11.75 seconds. Each case compiles and executes both original and transformed code.

This is meaningful differential coverage, not 160 copies of a getter test. It is a candidate for a smaller representative default matrix plus an explicit larger generated suite if further speed is needed. Preserve named edge cases and failure seeds. Do this after fixing the much more expensive indexing setup.

### 5. Test tasks mix different execution requirements

Companion's ordinary `test` task includes fast logic tests, full indexing, real JDWP child JVMs, UI process probes, visible windows, focus interaction, clipboard access, and screenshot generation. There are no existing JUnit tags separating those requirements.

[SearchEverywherePopupProcessTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/ui/views/SearchEverywherePopupProcessTest.java) launches four fresh JVMs and takes 10.54 seconds. Its cold AWT initialization check needs process isolation. Category cycling and listener disposal should be reviewed for in-process execution. [CompanionRenderingDefaultsTest](../companion/src/test/java/com/github/minecraft_ta/totalDebugCompanion/CompanionRenderingDefaultsTest.java) launches three JVMs and takes 6.12 seconds; fresh startup is relevant because it verifies properties applied before AWT initialization.

Recommendation: provide a quiet default test task, explicit integration and desktop tasks, and retain an aggregate verification path that runs the required coverage. Do not just exclude slow tests from `check`. Do not enable blanket JUnit parallelism first: Swing state, theme installation, global configuration, and popup factories need isolation before concurrent execution is safe.

## Suggested implementation order

1. Stop desktop interference with a shared UI fixture and a window guard. Separate actual focus, monitor-edge, and clipboard integration checks.
2. Make index inputs controllable in service tests while retaining real native build/cache behavior and full-JDK smoke coverage.
3. Remove the sidecar test's unnecessary twelve-second wait and move unasserted screenshot generation out of regular tests.
4. Separate task requirements and remeasure. Review generated matrix size and redundant process startup only if the remaining cost warrants it.

No blanket deletion is justified by this audit. A case-by-case redundancy review should ask what distinct failure each test catches and whether a smaller fixture catches the same failure. Similar evaluator, compiler, and debugger tests can protect different consumers and should not be merged based on names alone.

## Local evidence and reproduction

Audit artifacts are under `build/reports/test-audit`: `baseline.json`, `index-results`, `window-results`, invocation logs, and temporary profiling/probe sources. These are local build artifacts and are not committed. The event probe proves an onscreen occurrence; it is not a complete detector of every possible native-window flash.

The indexing sample used the checked-in wrapper with JDK 21:

```powershell
.\gradlew.bat '-Dorg.gradle.java.home=C:/Users/Admin/.jdks/temurin-21.0.12' :companion:test --tests '*LocalIndexTest.preservesAnInvalidInventoryWhileFallingBackToModFiles' --tests '*RuntimeIndexRecoveryTest.rebuildsAfterIndexedJarIsRemoved' -I build/reports/test-audit/timing.init.gradle --no-configuration-cache --console=plain
```

The UI sample used the same wrapper and JDK with `windows.init.gradle`, selecting `StatusInteractionTest.anInactiveHistoryPanelDoesNotReadNewEvents`, `NotificationPresentationTest.balloonsOnlyInterruptForNewUnseenProblemsAndNeverTakeFocus`, and `EditorTabsTest.close*`. Six cases passed; the onscreen-event audit returned failure on the event quoted above. The investigation did not rerun the entire suite or measure a post-fix speedup.
