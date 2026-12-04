
# &6Restricted Areas
- Restricted areas are highly confurable zones that automatically manages (if you want to) the teleportation of allowed players in specific areas.
- All restricted areas are stored LOCALLY in your installation folder (for example .minecraft) in the PlumbillerAddon directory. Coordinates of the restricted areas are obviously stored in in a .json archive but remain private (as long as you don't actively share the archive).
- You can enable or disable the rendering of areas if you want to, and change its color. When the player is near a border, it renders it too, you can also customize the color of borders or disable it completely by setting the transparency (alpha) to 0, if you just wanna see the outline.
- The HUD displays the name of the area the player is currently in. In parentheses it also displays the number of players that are allowed in the area. The HUD can be customized too, you can change the scale, transparency or disable it completely.
- In order to render the areas and automatically manage your teleport requests (if enabled), you need to enable the &6RestrictedAreas&r module in the meteor menu.
- Note: I recommend using this module in case teleport requests from random players are annoying for you when you are in your homes or other private areas, and you don't want to accidentally accept a teleport request from a stranger, or if you want to automatically accept teleport requests from trusted players in a specific area.


[[RestrictedAreas]]

- As you can see in the config you can configure the HUD if you want more visual information about the area you are in, and how many
players are allowed there. You can change the size, transparency or disable it.
- You can also choose if you want to render the area or not, and what colors you want to use for the lines and border (my favourite is rainbow mode). You can also choose between solid or pulsating render mode, tho I don't personally like the pulsating mode.
- You will also see a title displaying on screen when entering an area, or Wilderness when exiting. This can also be disabled.
- Last but not least (and the whole point of this module in the first place), you can set the command to accept trusted players in the area, and the command to deny the rest of the players. In the image you can see these are set to /tpy and /tpn, which are the commands for 6b6t server. If your server has different commands such as /tpaccept or /tpdeny you can change the default values. 
- If your server has a command to toggle on and off teleport requests you can configure it here (for 6b6t is /tpt). This will make you automatically completely disable teleport requests when inside a restricted area with no trusted players, and enable it back when you exit the area or allow at least 1 player. Basically it automatically manages /tpt for you. As always, you can disable this too if you wanna manage /tpt by yourself.


For more information check &4Commands -> Restricted areas