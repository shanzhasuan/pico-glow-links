# Glow Links

A relaxed garden puzzle for PICO Spatial SDK. Lift and move fixed-length light bridges between stone islands until the light reaches the flower. The garden sits horizontally below the controls, with large raised bridge handles for hand and controller interaction.

## Play

- Tap a connected stone to move the light within its reachable island.
- Select a bridge attached to that island, then lift and carry it to a highlighted matching gap. Bridges keep their length and cannot cross another bridge.
- Drag the raised handle or use the stone and landing controls. An interrupted drag keeps the bridge lifted; **Put back** restores it.
- **Undo**, **Reset**, and contextual **Hint** help you explore without a timer.
- Twenty gardens, earned stars, personal bests and progress are saved locally. The collection lets you choose any garden.

The bridge rules and twenty layouts are adapted from [Nodulus by Dan Kondratyuk](https://github.com/Hyperparticle/nodulus). Its MIT copyright and license notice is preserved in [licenses/nodulus-MIT.txt](licenses/nodulus-MIT.txt) and inside the app. See [the reference notes](docs/gameplay-reference.md) for the adaptation. The garden scene, Spatial UI and VR interaction are implemented for this project.

## Build

Requirements: JDK 17, Android SDK with platform 35 and Build Tools 35.0.1, and network access to the repositories in `settings.gradle.kts`. Set `ANDROID_HOME` or create your own untracked `local.properties` with `sdk.dir`. The Gradle wrapper downloads Gradle 8.13; the project uses Kotlin 2.1.20, AGP 8.13.2 and PICO Spatial SDK BOM 6.2.8. No Unity or Node environment is required.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Debug produces `app/build/outputs/apk/debug/app-debug.apk`. Release produces `app/build/outputs/apk/release/app-release-unsigned.apk`; platform signing is configured for VibeLab. Local release builds do not contain a private signing key. The bundled authored scene is already included, so the scene Editor and AI authoring tools are not required to build this repository.

To install a local debug build with an existing PICO CLI setup:

```bash
pico-cli device list --format json
pico-cli app install app/build/outputs/apk/debug/app-debug.apk --replace --device <serial>
pico-cli app launch com.glowlinks.garden --activity .platform.LaunchActivity --device <serial>
```

## Source

- Application ID `com.glowlinks.garden`; launcher `.platform.LaunchActivity`.
- Release version `V1.0.0`, version code `7`.
- Fixed, horizontal volumetric container `GlowLinksGarden`, default `1440 × 1440 × 1440 dp`.
- `game/BridgePuzzle.kt`: immutable bridge state, reachability, legal placement, undo/cancel and solver.
- `game/GardenController.kt`: level loading, hints and local progress.
- `content/GardenScene.kt`: native scene entities, hand/controller input and cached rendering.
- `content/HomeVolume.kt`: English tutorial, actions and level collection using SpatialUI and PicoTheme.
- `app/src/main/assets/gardens.json`: twenty converted layouts with legal witness solutions.
- `app/src/main/assets/GlowGarden.bundle`: authored garden environment; matching sidecar and compact runtime manifest are included.
- `design/`: portable click-based preview for reviewing layout and rules. It does not simulate native hand tracking or certify headset performance.

`GardenPuzzle.kt` and its tests retain the earlier port-rotation prototype; the shipped app uses `BridgePuzzle`.

The native bridge tests cover reachability, length constraints, crossing, stable pickup/cancel state, undo and solving. Headset validation has demonstrated first-level drag/drop completion. A 30-second steady runtime sample measured an average of 90 FPS after rendering optimization; this does not characterize every transient frame interval or individual comfort.

## Publishing

[Public repository](https://github.com/shanzhasuan/pico-glow-links). `vibelab.yaml` is the release configuration for the US account, with English product copy. Publishing assets, account state, device logs and private retrospective evidence are kept outside tracked release source. No publishing video is included.

To regenerate the level data, install PyYAML in a local virtual environment, clone the original Nodulus repository, and inspect `python tools/generate_bridge_levels.py --help`. Regeneration is optional for normal builds.
