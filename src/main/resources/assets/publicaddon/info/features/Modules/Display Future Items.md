# &6Display Future Items

Displays models, textures, and real item names for items and blocks introduced in newer Minecraft versions when playing with an older client on a newer server (via ViaVersion).
This is very useful when dealing with servers that update faster than your client version, like 6b6t. For example I use 1.21.11 and with this module I can see items from 26.1+.

Video tutorial: https://youtu.be/RKUIyVXeVzY?si=nnDkqtWt2HxS1xdI

[[DisplayFutureItems]]

- Diff-Only Asset Sync: Automatically checks the official Mojang's latest version and downloads the assets newer than your client version.
- Override Items: Replaces ViaVersion fallback/placeholder item textures and 3D models with the real item assets.
- Override Tooltips: Replaces placeholder names and server translation notices with the real localized item name.
- Debug Info: Optionally logs version-diff registry status on join and appends resolved future item IDs to item tooltips.
- Assets are cached locally in `PlumbillerAddon/FutureItems/` so they only need to be fetched once.
