# &9MapArt Helper Commands

All MapArt Helper commands are Meteor Client commands (prefixed with `.`).

## &3.mapartstudio
Opens the full-screen &6MapArt Studio&r GUI for browsing cached maps, arranging `W x H` layouts, managing groups/tags, exporting PNGs, and arming placement blueprints.

## &3.mapartgroup
Manages binary 128-bit UUID mapart groups, world corner selections, wall hanging, and unhanging:
- `.mapartgroup selector [on|off|toggle]` (alias: `.mapartgroup wand`) - Toggle Left/Right-click item frame corner selection mode.
- `.mapartgroup addbox` - Lock the current selected box so you can select additional walls.
- `.mapartgroup deselect` / `.mapartgroup cancel` - Clear corner selections (`cancel` also exits selector mode and stops active hang/unhang tasks).
- `.mapartgroup create <group>` - Save selected wall frames as a group (also saves the `W x H` layout for Studio and hanging).
- `.mapartgroup createkeep <group>` - Same as `create`, without clearing the current world selection.
- `.mapartgroup createmulti <prefix>` - Create separate groups (`prefix_1`, `prefix_2`, ...) from multiple locked boxes.
- `.mapartgroup append <group>` (alias: `add`) - Add maps from the current selection to an existing group.
- `.mapartgroup select <group>` (aliases: `set`, `use`) - Set the active mapart group for slot highlights.
- `.mapartgroup delete <group>` - Delete a saved group file.
- `.mapartgroup insert` - Add the filled map currently held in your main hand to the active group.
- `.mapartgroup compare <group1> <group2>` - Compare two groups and generate `_shared`, `_only_g1`, and `_only_g2` groups.
- `.mapartgroup hang [group|stop]` (alias: `disarm`) - Verify wall space and arm auto-hanging for a group's saved `W x H` layout.
- `.mapartgroup unhang [group|stop]` - Automatically unhang maps inside your selection or matching a group.
- `.mapartgroup info` / `.mapartgroup reset` (alias: `clear`) - Inspect or clear the active group.

## &3.exportmapimg
Exports maparts as PNG images to `PlumbillerAddon/mapart_exports/`:
- `.exportmapimg [NxM]` - Export the map wall you are looking at (or inventory maps if not looking at a wall).
- `.exportmapimg inv` (alias: `in_inv`) - Export loaded maps from your inventory, shulkers, and bundles.
- `.exportmapimg all_walls [NxM]` - Export every loaded map wall nearby.
- `.exportmapimg all_names` - Export every named mapart set nearby.
- `.exportmapimg by_name <map_name>` - Export a specific named mapart set.
- `.exportmapimg <x1> <y1> <z1> <x2> <y2> <z2> [NxM]` - Export all hung maps within a coordinate box.

## &3.exportmapnames
Exports all custom map names observed during the current session to a timestamped `.txt` file in `PlumbillerAddon/mapart_exports/`.

## &3.maphashcode
Displays and lets you click-to-copy the 128-bit image-content UUID hash of the filled map you are holding or looking at in an item frame (also notes if it is unlocked or semi-transparent).

## &3.deletedmapsnearby
Scans nearby item frames (within 128 blocks) and lists any filled maps whose server `MapState` is confirmed null/deleted along with their map ID and coordinates.
