# mcnet-plugin

Paper plugin that updates a server from its [mcnet](https://github.com/Juyens/mcnet) network on GitHub. It is meant for
hosts where mcnet cannot run. It is plain Java: it does not need git or mcnet on the host.

## Install

1. Copy `Mcnet-<version>.jar` to `plugins/`.
2. Set `repo` and `server` in `plugins/Mcnet/config.yml`. The repository has to be public.
3. If the network declares secrets, put a `.env` file with their values next to the server jar.

## Use

Push to the repository and restart the server. The plugin looks for changes while the server stops, and they are in
place on the next start. `/mcnet update` (permission `mcnet.update`) gets them ready without stopping.

## With mcnet-launcher

When mcnet-launcher started the server, the plugin only passes its commands on, and the launcher does the update and
the restart. Then `config.yml` is not used and nothing is updated on stop. The commands need `mcnet.update` too:

- `/mcnet status`: the installed commit and whether there is a newer one.
- `/mcnet update`: installs the changes and restarts the server, if there are any.

Before a restart, the plugin shows the players a title that counts down. Its text is in the `launcher.properties` of the
launcher.

The rest of this page is about the plugin on its own.

## What it changes

- Plugin jars whose hash is not the one in `server.json`. Each download has to match its hash.
- Files that changed in the network since the last update. The rest keep what was changed in the game. The first update
  replaces all the files of the network.
- Never the address and ports in `server.properties`, which belong to the host.

It does not delete plugins that are no longer in the network, and it does not replace the server jar: it only says when
the network asks for another one. If anything fails while it prepares an update, the server keeps the files it has.

## Build

`./gradlew build` with JDK 25. The jar is left in `build/libs/`.
