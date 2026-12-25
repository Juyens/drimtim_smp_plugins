# SMPHotplug

Loads, removes and reloads plugins while the server runs, and says when a restart is needed
anyway.

Requires Paper 26.2 (build 135) and Java 25, on Windows or Linux. It uses Paper's internals, so
check it again before moving the server to another Paper version.

Java prints a warning about native access when the plugin loads. To silence it, start the server
with `--enable-native-access=ALL-UNNAMED`.

## Commands

All of them need `smphotplug.admin`, which operators have.

| Command | What it does |
|---|---|
| `/hotplug load <jar>` | Loads a jar that is in the `plugins` folder, or several separated by commas |
| `/hotplug reload <plugin>` | Replaces a plugin, and those that use it, with what their jars have now |
| `/hotplug reload <plugin> all` | Restarts it together with the plugins it needs, for those that can only start along with them |
| `/hotplug unload <plugin>` | Removes a plugin, unless others need it |
| `/hotplug unload <plugin> all` | Removes it together with those others |
| `/hotplug check` | Tries again to let go of everything that was removed, which pauses the server a moment. What cannot leave, it says why and what to do |

Plugins that need others bring them along: if they are not running and their jars are in the folder,
`load` loads them too. If a plugin does not start, it is tried once more with the ones it calls
optional, and those leave again if they were not the reason. Add-ons that have to start with their main plugin go in the same `load`.
They start in the order that each one asks for, as when the server starts.

`unload` does not delete the jar, so the plugin comes back with the next restart. To update a
plugin, put the new jar in the folder and use `reload`. If the old jar is still there, the newest
file wins; delete the other one before restarting.

## How a plugin is removed

1. Its `onDisable` runs, and its events, tasks, commands and permissions go away. Nothing new
   can start.
2. What it was already doing in the background gets `grace-seconds` to finish. Its classes stay
   available meanwhile, which Paper's own disable does not do.
3. Threads that go on are asked to stop, and those that ignore it are ended by force, in the
   pause between two rounds of their work when they have one.
4. The server is searched for whatever still points to the plugin, and each reference is undone:
   the original value goes back, or the entry leaves its list. What is not understood is left
   alone and reported.

Databases and files that the plugin left open are closed. Players stay connected while a plugin takes
long to start.

Commands of the game that the plugin replaced or hid come back when it leaves.

If the plugin is still in memory and nothing explains it, `check` also lets the idle threads of
the server's pools end and be made again. The JVM compiles the plugin's code into the loop of those
threads, and it only lets go of it when they leave that loop. Work that is running is not touched.

The search runs outside the main thread. The pauses that remain are the plugin's own `onEnable`
and `onDisable`, which in big plugins take several seconds, the first time above all.

## Following what plugins start (experimental)

With `track-work: true` in `config.yml`, the threads, pools, delayed work and database connections
that a plugin starts are noted under its name, so removing it does not have to work out whose they
are. To do so, the code of each plugin is changed in memory while it loads: calls such as
`Thread.start()` go through SMPHotplug first. The jars are never touched.

It complements the search in memory and does not replace it. It cannot see what the server or Java
keep of a plugin, nor what a plugin does through reflection or from libraries that it loads by
itself. It is off by default.

## When to restart anyway

- When a plugin that stays remembers one that left, as those with add-ons do, reloading it is enough.
  The command names it.
- When the command says so. After ending a thread by force, check that plugin's data too.
- When a plugin makes the terrain of a world. A loaded world keeps the generator it started
  with, so the old copy stays until the world closes. `/hotplug check` saves and closes it when nobody is in it;
  its files stay. The main world only closes with the server.
- When a plugin adds things that Minecraft only reads at startup, such as registries or data
  packs. The command names them.
- When a plugin says that it does not support reloads. Everything it registered is cleaned, but
  nobody can promise that it starts well with players online.

No tool can know whether a plugin saved everything it had in memory. That depends on its
`onDisable`, the same as when the server stops.

## Native library

The jar includes a small library, built from `native/hotplug.cpp`, for what Java cannot do by
itself: listing loaded classes, seeing whose code a thread runs, ending a thread that ignores
interrupts and reaching private fields. After changing it, build it for every platform from the
`native` folder, with `JAVA_HOME` pointing to a JDK 25:

```sh
uv run --no-project --with ziglang python build.py
```
