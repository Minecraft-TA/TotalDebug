# TotalDebug product language

Terms used in the [product vision](VISION.md). These definitions describe the intended product concepts, not a list of implemented features.

## Language

**Installed mod instance**:
A particular mod version as part of a selected Minecraft environment, together with its applicable configuration, registered content and resources.
_Avoid_: Using the mod's name alone when the selected version or environment changes the answer.

**Inspection subject**:
The thing a user is examining, such as an installed mod, a registered item type, a particular item stack, a placed machine, a configuration entry or a resource. A definition and a particular live occurrence are distinct subjects.

**Integration**:
Knowledge and behavior that connect a Minecraft or mod facility to understandable inspection information or actions in TotalDebug. An integration may be provided by TotalDebug or by an authored plugin.

**Authored tool**:
A saved, reusable operation written in TotalDebug that targets an inspection subject and returns structured facts. It can be run again from Companion, a script or an agent.
_Avoid_: Calling it a plugin. An authored tool contributes an operation and its result; custom windows and managed lifecycle belong to a TotalDebug plugin.

**TotalDebug plugin**:
A reusable extension authored and run through TotalDebug that adds workbench or game-interaction capabilities, potentially including custom windows and integrations.
_Avoid_: Confusing a TotalDebug plugin with a Codex plugin or requiring every integration to be a change to TotalDebug itself.

**Direct server access**:
Companion connected to a running Minecraft server independently of a Minecraft client or logged-in player. This is the user's primary meaning of "headless"; Companion's desktop UI can remain open.
_Avoid_: Treating a GUI-less Companion process as the requirement, or confusing a live server connection with offline browsing.

**Connected setup**:
A planned or placed arrangement of game objects whose connections, orientation, configuration and supplied resources determine how they work together.

**Simulation**:
A controlled execution or model of a proposed setup under stated conditions. Its result is distinct from both the proposed plan and observations of the setup in the user's real world.
