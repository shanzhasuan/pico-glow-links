# Original gameplay and VR adaptation

Reference: https://github.com/Hyperparticle/nodulus

Nodulus has fixed stones and movable bridges of fixed length. A bridge may only be lifted from the player's connected island. Lifting can split that island; the chosen hinge determines which side the player remains on. Placement requires a free nearest-neighbor gap of the same length, no crossing with another bridge, and contact with the player's current island. The goal is to reach the flower island. This differs from rotating fixed port tiles.

The new Spatial implementation adapts the first twenty curated MIT-licensed Nodulus layouts. It keeps the rules and adds pointer/hand bridge pickup, three-dimensional dragging and landing guides, a moving light seed, undo/reset, contextual hints, local progress and optional stars. The garden is horizontal, larger, and placed at the lower part of its volume; it remains a PICO Spatial SDK app.

GitHub attention was checked at 634 stars during this session. This is repository attention, not proof of player popularity, sales or a hit game. The earlier popularity claim and the port-tile simplification were not sufficiently grounded in the original game.

The source MIT notice is included under licenses/ and APK assets/licenses/. Original music, art, Unity plug-ins and runtime are not incorporated. Source logic is implemented in Kotlin using the project's Spatial SDK.

All twenty converted initial states are unsolved; exact legal solution sequences are stored in gardens.json. The conversion verifies bridge length, overlap and reachable-hinge constraints. Final native interaction/appearance/FPS acceptance is a separate gate.

Reference commit: fbf9ee50e86dc22b95332edd292721e51f4812bf
