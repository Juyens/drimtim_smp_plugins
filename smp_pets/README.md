# SMPPets

Pets for a Paper 26.2 server, with [BetterModel](https://github.com/toxicity188/BetterModel)
models. Players unlock them by collecting fragments, never with money.

- Fragments are items. Right-clicking one adds it to the player's balance.
- With enough fragments a pet is unlocked in `/pet`, and more of them raise its level.
- Each pet can have abilities that get better with its level, skins, and be ridden.

## Installing

1. Install BetterModel 3.9.0 and put the models in `plugins/BetterModel/models`. The
   bundled pets use `rduck_*`, `christmas_cat_*` and `Troyis_*ElementalPet`, which are
   licensed and not part of this repository.
2. Remove AdvancedPets if it is there, since it also uses `/pet` and `/pets`.
3. Copy `SMPPets-<version>.jar` to `plugins/` and restart the server.

## Commands

`/pets` is the same as `/pet`.

| Command | Permission | Default |
|---|---|---|
| `/pet` | `smppets.use` | everyone |
| `/pet summon <pet>`, `/pet dismiss`, `/pet menu` | `smppets.use` | everyone |
| `/pet sit`, `/pet ride`, `/pet rename [name]` | `smppets.use` | everyone |
| `/pet fragments` | `smppets.use` | everyone |
| `/pet fragments view <player>` | `smppets.admin` | op |
| `/pet fragments give\|take\|set <player> <type> <amount>` | `smppets.admin` | op |
| `/pet fragments item <player> <type> <amount>` | `smppets.admin` | op |
| `/pet grant\|revoke <player> <pet>` | `smppets.admin` | op |
| `/pet level <player> <pet> <level>` | `smppets.admin` | op |
| `/pet reload` | `smppets.admin` | op |

Except for `item`, the admin commands also work with players who are offline, and all of
them from the console. `smppets.rename.colors` lets players use colors in names.

## Handing out fragments

Any plugin that runs console commands can do it, such as a MythicMobs boss:

```
pet fragments item <player> fire 3      the items, which can be traded
pet fragments give <player> fire 3      straight to the balance
```

Plugins can use `PetFragments` from Bukkit's `ServicesManager`, and listen to
`PetUnlockEvent`.

## Fragments

They are in `fragments.yml`. Each one is any item, an item with a resource pack model
(`item-model`) or a head with a skin (`texture`). The plugin recognizes them by a hidden
tag, so a renamed item or an identical head is worth nothing, and their look can change
without affecting the ones already handed out.

## Pets

Each file in `pets/` is a pet, and its name is the id. A file with a mistake is left out
and the console says which option is wrong.

| Option | Meaning |
|---|---|
| `name`, `lore`, `icon` | How it looks in menus |
| `model` | The BetterModel model |
| `texture` | A texture variation of the model, as `group:name` |
| `scale`, `speed` | 1 is normal |
| `name-height` | Blocks from the ground to its name. Follows the model by default |
| `mount` | `none`, `walk` or `fly` |
| `unlock` | Fragments to unlock it. Leave it out to make it free |
| `levels` | Fragments for each level from 2 up |
| `skins` | Other looks, each with `name`, `model` or `texture`, `cost`, `permission` and `icon` |
| `abilities` | See below |

BetterModel plays the animations `idle`, `walk` and `spawn` by itself. Clicking and riding
need a `hitbox` or seat bone in the model.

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

**Variables:** `level`, `damage`, `health`, `max_health`, `food`, `y`, `sneaking`,
`sprinting`, `flying`, `gliding`, `in_water`, `burning`, `night`, `other_health`,
`other_max_health`, `other_distance`. Descriptions only have `level`.

**Triggers:** `passive`, `repeating`, `attack-player`, `attack-mob`, `shoot-player`,
`shoot-mob`, `defend-player`, `defend-mob`, `defend-projectile`, `kill-player`, `kill-mob`,
`death`, `fall-damage`, `fire-damage`, `explosion-damage`, `drown-damage`, `other-damage`,
`mine`, `eat`, `fish`, `jump`, `sneak`, `right-click`, `shoot-bow`, `item-break`.

**Targets:** `owner` (default), `other`, `nearby-mobs` and `nearby-players`, these two with
`radius`.

| Effect | Options |
|---|---|
| `potion` | `effect`, `ticks`, `amplifier`, `particles` |
| `cure` | `effect` |
| `attribute` (passive only) | `attribute`, `amount`, `operation` |
| `heal`, `damage`, `experience` | `amount` |
| `change-damage` | `multiply`, `add` |
| `cancel-damage`, `extinguish`, `teleport-behind` | |
| `burn`, `freeze`, `invulnerable`, `air` | `ticks` |
| `lightning` | `damage` |
| `explode` | `power`. Never breaks blocks |
| `push`, `pull` | `strength` |
| `launch` | `up`, `forward` |
| `feed` | `food`, `saturation` |
| `repair` | `amount`, `slot` |
| `give-item` | `material`, `amount` |
| `particle` | `particle`, `count`, `spread` |
| `sound` | `sound`, `volume`, `pitch` |
| `message`, `action-bar` | `text` |
| `title` | `title`, `subtitle` |
| `command` | `command`, run by the console, with `{owner}`, `{target}` and `{level}` |
| `animation` | `animation`, played by the pet |
| `wait` | `ticks` before the effects after it |

Passive abilities last while the pet is out and only take `potion` and `attribute`.
Abilities skip anything another plugin cancelled, such as fights in protected regions.

## Data

Balances, pets and skins are in `pets.db` (SQLite). Its `movements` table keeps every
fragment won or spent, with the reason and the time.

## Building

You need JDK 25. `./gradlew build` leaves the jar in `build/libs`.
