# &6MapArt Studio

A full-screen visual studio built into Minecraft for browsing every loaded or cached mapart, organizing collections, arranging multi-map grids, and arming world auto-placement blueprints.

Open it anytime with &3.mapartstudio&r.

## &eBrowser Panel
- Browse all loaded and locally cached maps per server, filter by name, `#id`, UUID hash, or custom tags (`NSFW`, etc.), and manage saved mapart groups.
- Right-click any map or group to tag it, inspect it, add/remove it from groups, export PNGs, or share it directly in &dPlumbillerChat&r.

## &eCanvas & Auto-Arranger
- Build custom `W x H` multi-map grids visually by painting/dragging maps onto cells and rotating tiles.
- &bAuto-Arrange:&r Automatically stitches and arranges related map tiles into a complete `W x H` wall layout by edge matching.
- Save and load reusable layouts in `PlumbillerAddon/mapart_layouts/` and export full stitched artworks as PNGs into `PlumbillerAddon/mapart_exports/`.
- Arm any arranged grid as a live world blueprint to hang the entire mapart wall automatically with &6MapartHelper&r.

## &eInspector Panel
- High-resolution map preview with rotation controls and analysis masks (`Normal`, `Transparent`, `Staircase`, `Water`, `Noobline`).
- Displays full metadata including map ID, 128-bit content hash UUID (click to copy), lock state, world item frame coordinates, and group membership controls.
