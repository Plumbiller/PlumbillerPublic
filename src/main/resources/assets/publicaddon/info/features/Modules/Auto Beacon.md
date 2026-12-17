# &6Auto-Beacon

Automatically builds the beacon pyramid below the nearest beacon using selected beacon-base blocks. Made by &6_SYSTUMMM&r.

Video tutorial: https://youtu.be/jVnxh0Oo3SQ?si=yG7mfaOrNJnyz-85

[[AutoBeacon]]

## &eBeacon & Materials
- Set `Height` to build 1–4 pyramid layers below the beacon. The default is 4 layers.
- `Blocks` controls which beacon-base blocks the module can use. Iron, gold, emerald, diamond, and netherite blocks are selected by default.
- `Search Range` controls how far away beacons can be detected (default 12 blocks, configurable up to 32).
- The module selects a matching hotbar stack or swaps a matching block from the inventory into the selected hotbar slot.

## &eBuilding
- `Blocks Per Tick` controls the placement burst size. It can be entered manually up to 64; the slider goes up to 20. The default is 1.
- `Place Delay` sets the ticks between bursts (default 1).
- `Place Range` limits how far away placement faces can be (default 4.6 blocks).
- `Rotate` aims server-side before placing; when disabled, it visibly turns the camera toward the target.
- `Swing` controls whether the hand swings after a successful placement.
- After finishing one beacon, Auto-Beacon continues looking for another nearby beacon. Completed beacons are skipped until the module is toggled off and on again.

## &eChat
- `Hide Coordinates` replaces the coordinates in the beacon found and finished messages with a hover-only `[Coords]` label. On by default. Turn it off to show coordinates directly in chat.

## &eRendering
- `Render Plan` draws the missing pyramid positions.
- `Shape Mode` chooses `Lines`, `Sides`, or `Both` (default `Lines`); `Side Color` and `Line Color` customize the preview.
