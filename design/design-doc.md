# Glow Links design and native handoff

Revision: 2026-11-27. The final shipped bridge rules and placement are described in [the current game design](../docs/game-design.md) and [README](../README.md). The historical design details below describe the earlier port-rotation proposal; they are retained as design history and do not define current runtime behavior.

The user selected a calm, replayable light garden and PICO Spatial SDK because Unity is not installed. The user explicitly requested attractive, realistic model/environment appearance and welcomed PICO AI Generation Service production. Default language is English and the intended publishing region is US.

## Current materials

- [Interactive control and puzzle preview](preview.html)
- [Generated region index](preview-regions.json)
- [Realistic garden appearance reference](assets/garden-reference.jpeg)
- [Game rules and scope](../docs/game-design.md)
- [Twenty designed gardens](assets/gardens.json)
- Final authored scene: supplied separately by `scene-production/`; a reference image is not the packaged 3D result.

## Container and ownership

Primarily 3D content with supporting 2D controls. Use the generated Volumetric DefaultWindowContainer, 960 × 960 × 960 dp. Render the garden in a SpatialView with an identity placementOwner and a separate fittedSceneRoot. The root owns one uniform fit based on measured runtime bounds. Root 2D controls use SpatialUI under PicoTheme, with a single Regular material content backdrop. The Preview's neutral browser stage is presentation only.

The garden board occupies local X/Z, Y-up, at the authored tray surface. North is -Z; front is +Z. The authored center StoneInset surface was measured at Y=0.055 m, separately from the outer rim. Node centers are Y=0.0675 m for their 0.025 m bodies, putting the bottoms on the center support. The 5 × 5 board uses approximately 0.10 m tile spacing before uniform scene fit. The reference image and perspective grid in Preview illustrate the layout and appearance; native artwork consists of actual modeled environment and independent interactive nodes. Do not flatten the 3D game into this image.

## UI and state

Play page: current garden title, garden/move/flower status, level-specific tutorial, Undo/Reset/Hint, and Next garden after all flowers are energized. On Garden 20, this action is labeled All gardens and opens the collection. An optional efficiency result never blocks advancement. Garden selection exposes all twenty gardens and saved completion. Back restores the unchanged working board. UI labels, disabled states, callbacks, reading order and selected garden change together.

The rotating pieces use immutable GardenState. An edge conducts only when neighboring ports match. Fixed/blocked cells do not consume moves. Hints highlight a mismatched port toward a supplied valid solution and do not rotate it. Undo restores rotation and move count. Reset restores the initial working board while saved completion/best results remain. App preferences store completion and the current board across relaunch.

2D controls use mapped native SpatialUI Button and Text components. Core 3D controls have collision/interaction targets and the same rotation callback as their published supported semantics. Actual runtime accessibility capabilities and SDK opt-in constraints must be checked separately.

## Assets and limits

`assets/garden-reference.jpeg`: original supported US image generation, a layout/material reference only. It shows a realistic wooden tray with moss, ferns, pebbles and terracotta accents. The center remains open and decorations cannot hide puzzle targets. Generated native foliage/environment must be inspected against this direction.

US image generation is supported; US text/image-to-3D is currently unsupported. The region and credentials remain US. Local/Editor-modeled 3D assets and supported US image references/textures are the available production route. Record any asset, screenshot, native interaction or launcher design gap explicitly; Web preview is not runtime acceptance.

Launcher artwork is an original potted flower with a gold light route, in two meaningful layers: [background](assets/app-icon/icon_bg.png) followed by [foreground](assets/app-icon/icon_fg2.png). The [composite](assets/app-icon/icon_preview.png) is a presentation preview, not an upload layer. Both layers use a shared 1024 × 1024 canvas, real alpha and a Display P3 profile. Geometry masks are supersampled; face gradients are shaded in linear P3. Reference R05 supplies the exact background anchors and rounded green branch cues; terracotta and cream are content-led plant materials. File checks have passed; independent visual and launcher/device checks remain pending. Engineering uses pico-cli project icon create for SDFs and Android resources.
