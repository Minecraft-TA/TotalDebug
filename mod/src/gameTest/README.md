# Native behavior GameTests

Compile the fixtures without starting Minecraft:

```powershell
$env:JAVA_HOME = 'C:/Users/Admin/.jdks/temurin-21.0.12'
.\gradlew.bat :mod:gameTestClasses
```

Run the isolated headless NeoForge test server:

```powershell
.\gradlew.bat :mod:runBehaviorGameTest
```

The working directory is `build/behavior-gametest-run` at the repository root. The world is `behavior-test-world` below it. The run requests port `0`; NeoForge's GameTest server does not open a multiplayer listener. It stops and reports a failing process status when required tests fail. It does not start a graphical client, Companion, or a shared Minecraft instance.

The `total_debug_tests` mod loads only in this run. Its before-batch hook enables server scripts in the isolated test configuration. `behaviorFixtures` compiles ordinary Java fixture classes during the build. The class bytes are copied as `.bin` resources alongside matching source, so NeoForge does not discover them as runtime classes. The game installs those prepared bundles with the production loader. No Java compiler runs in the test server.

The five tests exercise registered item components and block entities, stack copies, native callbacks and result types, survival placement, object serialization and restoration, shared callback failure, native ticking across replacement, and removed-block dispatch. They also exercise server PREPARE, APPLY and BIND_HELD, the scripts-enabled policy, and rejection of a stale world token or an ordinary item. They do not simulate network prediction on a graphical client or unload and reload an entire chunk. The empty 5 by 5 by 5 structure is stored in `resources/data/total_debug_tests/structure/empty.nbt`.
