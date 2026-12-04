&9Restricted Areas Commands

The restricted area command is a meteor client command, meaning it is not a slash command, it's used by running .restrictedarea (subcommands) or its alias which is .ra (subcommands).

&3.ra create (name) <area>
This command creates a new restricted area. It requires 2 arguments: the name of the area and optionally how big you want the area to be in every axis. The default size is 100 blocks.

&3.ra delete (name)
This command deletes an existing restricted area. It requires 1 argument: the name of the area.

&3.ra list
This command lists all the restricted areas.

&3.ra allow (name) (player)
This command saves a player as trusted in a specific area. It requires 2 arguments: the name of the area and the player to allow. If the autoaccept (/tpy) config is enabled, it will automatically accept the allowed players' teleport requests when inside the area.

&3.ra revoke (name) (player)
This command revokes a player's access to a specific area where you have previously allowed them with the allow subcommand. It requires 2 arguments: the name of the area and the player to revoke.

&3.ra players (name)
This command lists all the players that have access to a specific area. It requires 1 argument: the name of the area.

&3.ra cancel
If the auto accept config is enabled and the module detects a trusted player teleport request, it won't actually accept it immediately, instead it will wait for 10 seconds before accepting it. If you change your mind and you decide you don't want to accept the request from this trusted player, you always have this 10 seconds window to type .ra cancel and it won't be accepted. You can't disable this.
Auto accept will always take 10 seconds to execute, just in case.

&3.ra modify
- .ra modify name (area name) (new name)
- .ra modify area (area name) (new size)
- .ra modify position (area name) < ~ ~ ~ | x y z >