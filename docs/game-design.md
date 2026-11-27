# Glow Links game design

Glow Links is a calm, English PICO Spatial SDK game for a US release. Its final rules follow the bridge-moving puzzle in MIT-licensed Nodulus, with a horizontal garden, native Spatial UI and large VR interaction targets. The earlier port-rotation prototype is no longer the shipped experience.

## Rules and first release

Twenty curated layouts contain fixed stone islands, fixed-length movable bridges, a light and a flower. The light moves within its connected island. A bridge attached to that island can be lifted and carried to a free gap of the same length. Bridges cannot cross. Reaching the flower completes the garden.

Undo restores the last stable state and move count. Reset returns to the current starting layout. Contextual hints are computed from a legal solver path. Put back cancels a lifted bridge; an interrupted drag preserves the lifted state for another placement attempt. Stars and personal bests are optional, all gardens are accessible from the collection, and progress is saved locally. There is no countdown or forced locomotion.

## Placement and interaction

The garden lies on the local X/Z plane below the player's normal sightline, shifted toward the player within a fixed `1440 × 1440 × 1440 dp` volumetric container. English instructions and action/level controls sit above it. Stone centers are at authored Y=0.0675 m above the Y=0.055 m support surface before uniform fit.

Raised, enlarged bridge handles support hand and controller pointers. Native tap/drag input and published accessibility actions use the same game controller. Foliage stays around the tray perimeter, keeping the puzzle center visible. Logical state changes update the board; held-handle motion updates only its pose during drag.

## Production and validation

The locally authored garden uses a verified Spatial bundle and matching sidecar. SGS supplied a visual reference; unavailable US 3D generation was replaced by local/Editor scene production while preserving the selected region. A precisely scoped native limestone material corrects the persisted green StoneInset material without changing geometry or support height.

All twenty supplied witness solutions are legal. Tests cover bridge constraints, reachability, undo/cancel and solving. A first-level hand drag/drop completion was observed on the headset. Runtime FPS sampling and individual comfort have separate evidence limits; build success alone does not establish either.

See [gameplay-reference.md](gameplay-reference.md) for Nodulus attribution and [README.md](../README.md) for the build instructions.
