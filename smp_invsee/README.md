# SMPInvSee

Lays out the window of SunLight's `/invsee` like the real inventory, and makes it view only unless
the viewer may edit.

Requires Paper 26.2 and SunLight. SunLight keeps the command, its permission, its messages and the
loading and saving of offline players: this plugin only replaces the window.

## The window

| Row | What it shows |
|---|---|
| 1 | Helmet, chestplate, leggings, boots and, after a pane, the off hand |
| 2 to 4 | The main inventory, in the same order |
| 5 | The hotbar |

The slots left over are gray panes that cannot be taken. Armor slots only accept their piece, and
shift+click puts armor on.

The title is `title` in `config.yml`.

## Permission

| Permission | Who has it | What it allows |
|---|---|---|
| `drimtim.invsee.edit` | Nobody | Taking, moving and adding items. Without it the window is view only |

Nobody can edit their own inventory this way: two windows over the same items could duplicate them.

## How it works

The window has no copy of the items. Each slot reads and writes the real inventory, so nothing can
be duplicated or lost between the two. It closes when its owner leaves, before the server saves
them, and when an offline owner joins, before the server loads them.

It uses the server's internals and the name of a class of SunLight, so it has to be built and tried
again after updating either.
