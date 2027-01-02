# SMPPack

Asks for the server's resource pack before players enter the world, and lets in only those who
load it. Nobody is left frozen among mobs while it loads, and everyone inside has the pack.

Requires Paper 26.2. Another plugin builds and serves the pack: [ResourcePackManager](https://modrinth.com/plugin/resourcepackmanager)
by default, with `autoHost` and `samePortHosting` on.

## What a player sees

| What they do | What happens |
|---|---|
| Accept | The pack loads and they enter |
| Decline | They are not let in, and see `messages.declined` |
| Accept, but it fails or takes longer than `max-seconds` | They are not let in, and see `messages.failed` |
| Join before the pack can be downloaded | They see a progress bar, and `messages.not-ready` if it takes longer than `max-seconds` |
| Join after a plugin changed its images, before the pack has them | They see a progress bar, up to `pack.max-build-seconds` |

The game remembers a no and answers by itself from then on. When that happens the plugin asks again
as a required pack, so joining again is enough to accept it. A second no shows the game's own text.

## Changing the pack

Nothing has to be edited here. The address carries the hash of the pack, so the next player to join
gets the new one.

The packs in `pack.sources` are compared with the built one. ResourcePackManager takes over a minute
to include their changes, and meanwhile it still serves the previous pack. If the server stopped in
the middle of a build, the next start serves no pack until it is built again, even when nothing
changed.

The progress bar follows the files that ResourcePackManager copies to the folder next to the built
pack, which is most of the work. The time before and after that is the one of the last build, saved
in `last-build-seconds.txt`.

## Settings

The texts, the time limit and where the pack is are in `config.yml`. `/smppack reload` applies them
(`smppack.reload`, operators).

## How it works

Paper lets plugins hold a connection in the configuration phase, before the player has a world. The
pack is sent there, at the address each player joined with.

ResourcePackManager has no setting to serve the pack without also asking once inside, so this plugin
removes its join listener. If an update renames it, players would be asked twice.
