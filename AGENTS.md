<!-- pico-cli:plugin-context:pico-spatial-agentic-tools:start -->
## Plugin Context

### Spatial Accessibility Runtime Fast Path

For gameplay or a business goal, load the `spatial-accessibility` Skill directly.
Reject requests requiring real-time reactions before code, device queries or dispatch.
Unknown scenes fail closed. A supplied source-proven static initial state uses one goal
call without an extra setup query; cosmetic NPC movement alone does not reject the task.

For a clear single action, when project instructions already declare the CLI entry, device,
package, target and action arguments, use this fast path:
- execute exactly one declared `interact act` command, one `interact route` command for a
  Contract-declared cross-surface target, or one `interact batch` command for multiple
  ordered actions;
- do not read additional plugin context, invoke a Skill, inspect source, query first, call
  `--help`, or repeat a performed mutation;
- use `--action <string-key>` and `--arguments '<json-object>'`; never use `--args`,
  `--key`, or put JSON after `--action`;
- append `--refresh never --compact --format json` for local transform actions;
- return dispatch results separately from application goal completion; `performed` is not
  completion evidence.

Exact single-action shape:

```bash
pico-cli interact act --device <serial> --package <package> \
  --semantic-id <semantic-id> --action <string-key> \
  --arguments '<json-object>' --refresh never --compact --format json
```

Exact cross-surface shape:

```bash
pico-cli interact route --device <serial> --project <app-project> \
  --component <contract-id> --action <string-key> \
  --arguments '<json-object>' --compact --format json
```

For development, authoring, audit, unknown targets or arguments, ambiguity, or runtime failure, read `./PICO-SPATIAL-AGENTIC-TOOLS.AGENTS.md` for the full PICO Spatial plugin guidance.
<!-- pico-cli:plugin-context:pico-spatial-agentic-tools:end -->


## Glow Links project facts

- This is the light-garden game in this repository, applicationId com.glowlinks.garden, launcher .platform.LaunchActivity.
- Keep Spatial SDK BOM 6.2.8 and the generated Volumetric GlowLinksGarden container unless the user requests an SDK/container change.
- Use SpatialUI and PicoTheme for every 2D control. Material/Material3 is forbidden.
- BridgePuzzle.kt owns pure bridge connectivity and immutable state; GardenController.kt owns Android asset loading and persistence; HomeVolume.kt owns UI; GardenScene.kt owns app-side ECS interaction, bloom and scene resources.
- Twenty MIT-licensed Nodulus bridge layouts are converted by tools/generate_bridge_levels.py; BridgePuzzle.kt owns fixed bridge lengths, reachable islands, pickup/place constraints and undo. Every supplied solution is verified.
- Native scene hierarchy is placementOwner identity -> fittedSceneRoot uniform fit -> authored environment and separate puzzleBoard. North is local -Z; +Y up; +Z front/user. Center support is measured at Y=.055 m; node centers .0675 m for .025 m bodies.
- Reuse scene-lifetime meshes/materials; rebuilding nodes after intentional level change must preserve resources, and dispose the hierarchy before closing resources.
- Actual bundle keys come from a verified handoff/runtime manifest; do not infer them from bundle/scene filenames. Bundle entries must be uncompressed in the APK and verified before install.
- Continue recording skill/tool defects with actual event time, tool-return time and write time separately. Keep tokens/auth codes/signed URLs out of logs; docs/postmortem contains source evidence and later Feishu draft.
- The app is intended for the US publishing account. Do not switch the saved PICO region or credentials to enable unsupported US 3D generation. US images are supported; 3D environment uses local/Editor authoring.
- Build with ./gradlew :app:testDebugUnitTest :app:assembleDebug. Use explicit actual device targeting for install/launch and retain verified candidate/evidence scope.
