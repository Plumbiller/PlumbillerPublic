&6Better Tab Fix

This module fixes the tab list sorting on 6b6t. It automatically sorts players based on a customizable rank hierarchy (e.g., OWNER > Legend > APEX ...) or alphabetically. Sorting mode is configurable.

[[BetterTabFix]]

&eTab Scroll
- Allows you to scroll in tab so you are able to see more players.
- You can define the scroll mode: one by one, by columns, full tab.

&eBot Support
- Includes a feature to detect and tag bots in the tab list.
- You can define bot patterns using wildcards (e.g., `NotSus####` for 4 digits, `Saturn*` or `*Bot*` for any suffix).
- Detected bots are assigned a specific "Bot" rank priority (configurable in the hierarchy).
- Bots get a special `[Bot]` tag in the tab list (Dark Green tag, Green username).

&eFriend Support
- Integrated with Meteor Client friends.
- "Friend" is a distinct rank in the hierarchy, allowing you to place your friends at the top (or anywhere else) in the tab list.

&eSmart Priority
- If a player matches multiple roles (e.g., Prime and Friend), the module picks the highest priority role according to your hierarchy settings.

In the hierarchy # is for legend ultras in 6b6t, don't change that unless you're playing in a different server.