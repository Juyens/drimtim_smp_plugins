# SMPTags

A menu for a Paper 26.2 server where players preview, buy and equip the tags of
[CustomNameplates](https://github.com/Xiao-MoMi/Custom-Nameplates), and turn their chat bubbles
on and off.

- Each button is the tag itself, drawn around the name of whoever opens the menu.
- Green is the one in use, gray the ones already unlocked, and dark with a lock the rest.
- The price and what a click does are in the button's tooltip.
- Tags are bought with the server's money, after a confirmation, and are kept for good.

It uses the game's own dialogs. The backgrounds are images that the plugin adds to
`plugins/CustomNameplates/contents/images`, all starting with `smptags_`, and CustomNameplates puts
them in its resource pack. They can be edited there, or deleted to get the original ones back.

## Installing

1. Install CustomNameplates, LuckPerms, Vault and an economy plugin.
2. Copy `SMPTags-<version>.jar` to `plugins/` and restart the server.

## Adding a tag

1. Put its three images and its `.yml` in `plugins/CustomNameplates/contents/nameplates`.
2. Run `/nameplates reload`. Players have to download the resource pack again to see it.
3. Give it a price in `config.yml` and run `/tags reload`. Without one it costs `default-price`.

It shows up in the menu on its own. For the name to have its own color with that tag, add it to
`nameplate_color_prefix` and `nameplate_color_suffix` in CustomNameplates'
`configs/custom-placeholders.yml`.

## Commands and permissions

| Command | Permission | Default |
|---|---|---|
| `/tags` | `smptags.use` | everyone |
| `/tags reload` | `smptags.admin` | op |

Buying a tag gives the player `nameplates.equip.<tag>` in LuckPerms, so a tag can also be given
or taken away from there, or be part of a rank. The bubbles button changes `bubbles.send`.
Both are set on the player and not on their rank, so they stay when it changes.

## Configuration

`config.yml` has the prices and the size of the menu, and `messages.yml` has every text. Both are
applied with `/tags reload`. If a file has a mistake, the previous configuration stays active.

### Invisible gaps

The last row of a page can have fewer tags than cells, and the game can't leave a cell empty. With
`menu.invisible-gaps: true` those cells are buttons one pixel wide, which only show the first column
of the texture. To make them invisible, the resource pack needs its own version of `button.png`,
`button_highlighted.png` and `button_disabled.png`, in
`assets/minecraft/textures/gui/sprites/widget/`:

1. Add a transparent column to each side of the image, which makes it 202 pixels wide.
2. In its `.mcmeta`, set `width` to 202 and add 1 to the left and right `border`.

Every button of the game is then one pixel narrower on each side while playing on the server.

## Development

| Command | What it does |
|---|---|
| `./gradlew build` | Compiles, runs the tests and creates the jar |
| `./gradlew test` | Runs only the tests |
