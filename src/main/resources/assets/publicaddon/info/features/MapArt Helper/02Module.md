# &6MapArt Helper

A complete suite of tools for collecting, organizing, previewing, caching, exporting, hanging, and unhanging maparts.

[[MapartHelper]]

## &ePreview, Tooltips & Highlights
- &bMap Preview:&r Shows a live scaled preview of hovered filled maps directly inside tooltips (optionally inside chests/shulkers as well as your inventory).
- &bMap in Slot:&r Optionally renders loaded map textures straight inside inventory slots (automatically skipped if the standalone `map-in-slot` mod is installed).
- &bNSFW Blur:&r Automatically blurs maps tagged as `NSFW` across MapArt Studio, tooltips, inventory slots, held maps, and item frames.
- &bSlot Highlights:&r Color-codes maps in containers and inventory by status: in active group, duplicate, unlocked, unloaded, already hung in an item frame, spread across multiple containers, or unnamed.
- &bInvisible Item Frames:&r Control visibility of item frames holding maps.

## &eMap Caching & GUI Helpers
- Automatically caches observed maps locally in `PlumbillerAddon/map_cache/` per server, indexing by map ID, custom name, inventory position, Ender Chest position, and container position.
- Adds convenient container GUI buttons for quick map transfer, sorting, and bundle stow/take operations with configurable priority modes.

## &eWorld Selector & Auto Hanging
- Includes a Left-Click / Right-Click world corner selector for item frame walls (toggleable via keybind or `.mapartgroup selector`).
- Supports automated map wall hanging (checking wall space & matching saved WxH layouts) and automated unhanging with visual green/red frame highlights.
