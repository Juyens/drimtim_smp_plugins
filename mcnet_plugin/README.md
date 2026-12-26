# mcnet-plugin

Paper plugin that brings [mcnet-launcher](https://github.com/Juyens/mcnet-launcher) into the game. The launcher does the
updates and the restarts, and the plugin only passes its commands on and shows what it announces.

## Install

Copy `Mcnet-<version>.jar` to `plugins/`. It has no settings. When mcnet-launcher did not start the server, such as on a
local machine, the plugin does nothing.

## Use

The commands need the permission `mcnet.update`:

- `/mcnet status`: the installed commit and whether there is a newer one.
- `/mcnet update`: installs the changes and restarts the server, if there are any.

Before a restart, the plugin shows the players a title that counts down. Its text is in the `launcher.properties` of the
launcher.

## Build

`./gradlew build` with JDK 25. The jar is left in `build/libs/`.
