# SMPPets

Pets for a Paper 26.2 server, with [BetterModel](https://github.com/toxicity188/BetterModel)
models. Players unlock them by collecting fragments, never with money.

- Fragments are items. Right-clicking one adds it to the player's balance.
- With enough fragments a pet is unlocked from the menu, and more of them raise its level.
- Each pet can have abilities that get better with its level, skins, and be ridden.

## Installing

1. Install BetterModel 3.9.0. Eighteen pets bring their models inside the plugin. The duck,
   the cat and the elementals use `rduck_*`, `christmas_cat_*` and `Troyis_*ElementalPet`,
   which are licensed and not part of this repository: put them in
   `plugins/BetterModel/models`, or delete those files from `pets/`.
2. Remove AdvancedPets if it is there, since it also uses `/pet` and `/pets`.
3. Copy `SMPPets-<version>.jar` to `plugins/` and restart the server.

## Commands

`/pets` is the same as `/pet`.

| Command | Permission | Default |
|---|---|---|
| `/pet`, `/pet unlock`, `/pet help` | `smppets.use` | everyone |
| `/pet summon <pet>`, `/pet dismiss`, `/pet menu` | `smppets.use` | everyone |
| `/pet sit`, `/pet ride`, `/pet rename [name]` | `smppets.use` | everyone |
| `/pet fragments` | `smppets.use` | everyone |
| `/pet fragments view <player>` | `smppets.admin` | op |
| `/pet fragments give\|take\|set <player> <type> <amount>` | `smppets.admin` | op |
| `/pet fragments item <player> <type> <amount>` | `smppets.admin` | op |
| `/pet grant\|revoke <player> <pet>` | `smppets.admin` | op |
| `/pet level <player> <pet> <level>` | `smppets.admin` | op |
| `/pet list`, `/pet despawn <player>`, `/pet open <player>` | `smppets.admin` | op |
| `/pet display <pet>`, `/pet cleardisplays` | `smppets.admin` | op |
| `/pet reload` | `smppets.admin` | op |

The admin commands also work with players who are offline, except for `item` and `open`, and
from the console, except for the displays. `smppets.rename.colors` lets players use colors in names.

## Handing out fragments

Any plugin that runs console commands can do it, such as a MythicMobs boss:

```
pet fragments item <player> fire 3      the items, which can be traded
pet fragments give <player> fire 3      straight to the balance
```

## For other plugins

`PetFragments` gives and takes fragments, and `ActivePetLookup` tells which pets are out.
Both come from Bukkit's `ServicesManager`. The events are `PetUnlockEvent`, `PetSpawnEvent`,
`PetDespawnEvent` and `PetRideEvent`.

## Fragments

They are in `fragments.yml`. Each one is any item, an item with a resource pack model
(`item-model`) or a head with a skin (`texture`). The plugin recognizes them by a hidden
tag, so a renamed item or an identical head is worth nothing, and their look can change
without affecting the ones already handed out.

## Pets

Each file in `pets/` is a pet, and its name is the id. A file with a mistake is left out
and the console says which option is wrong. `pets/EXAMPLE.txt` has every option explained
and can be copied to start a new one.

| Option | Meaning |
|---|---|
| `name`, `lore`, `icon` | How it looks in menus, which show `lore` as `<description>` |
| `model` | The BetterModel model |
| `texture` | A texture variation of the model, as `group:name` |
| `scale`, `speed` | 1 is normal |
| `name-height` | Blocks from the ground to its name. Follows the model by default |
| `name-color` | Color of its name over the pet, unless the name has its own |
| `frame` | An image of the frames folder. By default the one with its id, or `default` |
| `mount` | `none`, `walk` or `fly` |
| `ambient-sound` | Heard now and then. Pets are silent without it |
| `unlock` | Fragments to unlock it. Leave it out to make it free |
| `levels` | Fragments for each level from 2 up, or `max` and a `cost` formula |
| `skins` | Other looks, each with `name`, `model` or `texture`, `cost`, `permission` and `icon` |
| `abilities` | See below |

BetterModel plays the animations `idle`, `walk` and `spawn` by itself. Clicking and riding
need a `hitbox` or seat bone in the model.

## Frames

With `name-frames: true` in `config.yml`, the name over each pet has a frame that fits its length.

1. The frames are the images in `plugins/SMPPets/frames`. Each pet uses the one with its id, or
   `default.png`, the only one that comes with the plugin.
2. The plugin makes `plugins/SMPPets/pack.zip` with them, and another plugin has to send it. For
   ResourcePackManager, create `plugins/ResourcePackManager/compatible_plugins/smp_pets.yml`:

   ```yaml
   isEnabled: true
   pluginName: SMPPets
   localPath: SMPPets/pack.zip
   zips: true
   cluster: false
   ```
3. With SMPPack, add `SMPPets/pack.zip` and the folder `assets/smppets/` to `pack.sources`.

An image is a left end of 16 pixels, a middle of 16, 32, 64 or 128, and a right end of 16. The
middle is repeated and cut to fit, so its sides should match. It is 37 pixels tall: 3 for what sticks
out above, 29 for the box and 5 for what hangs below. `/pet reload` applies the changes, and players
see them after downloading the resource pack again.

## Menus

They are in the `menus` folder, and every button, text and slot can be changed.

| File | Menu |
|---|---|
| `main.yml` | The pets a player has. `/pet` |
| `unlock.yml` | Every pet and the fragments it takes. A click unlocks it |
| `pet.yml` | The options of the pet that is out. Opened by right-clicking it |
| `skins.yml`, `levels.yml` | Its skins and levels |

Renaming from the menu takes the next chat message as the name, or `cancel`.

## Abilities

```yaml
abilities:
  ignite:
    description: "Sets enemies on fire for {2 + level * 0.5}s"
    trigger: [attack-player, attack-mob]
    min-level: 2
    chance: 20 + level
    cooldown: 5
    condition: health < max_health / 2
    disabled-worlds: [spawn]
    effects:
      - type: burn
        ticks: 40 + level * 10
        target: other
```

Every number can be a formula with `+ - * / %`, comparisons, `&&`, `||`, `!`, and `min`,
`max`, `random`, `round`, `floor`, `ceil` and `abs`. Times are in ticks, except
`cooldown`, in seconds.

`pets/EXAMPLE.txt` lists the variables, the 41 triggers and the 71 effects with their
options. An effect is applied to its `target`: `owner` (default), `other`, `nearby-mobs` or
`nearby-players`, these two with `radius`.

Passive abilities last while the pet is out and only take `potion`, `attribute`, `fly` and
`permission`. Abilities skip anything another plugin cancelled, such as fights in protected
regions. Explosions never break blocks, felling and area mining go through the usual checks
for each block, and no effect takes an item away from another player.

## Pets for ranks

With `pet-permissions: true` in `config.yml`, whoever has `smppets.pet.<pet>` can use that
pet without unlocking it, for as long as they have the permission.

## Data

Balances, pets and skins are in `pets.db` (SQLite). Its `movements` table keeps every
fragment won or spent, with the reason and the time.

## Building

You need JDK 25. `./gradlew build` leaves the jar in `build/libs`.
