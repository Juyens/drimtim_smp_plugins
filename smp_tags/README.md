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

## Tags that move

The tags in `plugins/SMPTags/animations` move over the players' heads and in the menu. No animation
comes with the plugin, and it needs PlaceholderAPI.

1. Put the animation of a tag in that folder: `<tag>.json`, `<tag>_left.png`, `<tag>_middle.png` and
   `<tag>_right.png`. Each image is a grid with every different drawing of that part.
2. The plugin makes `plugins/SMPTags/pack.zip` with them, and another plugin has to send it. For
   ResourcePackManager, create `plugins/ResourcePackManager/compatible_plugins/smp_tags.yml`:

   ```yaml
   isEnabled: true
   pluginName: SMPTags
   localPath: SMPTags/pack.zip
   zips: true
   cluster: false
   ```
3. With SMPPack, add `SMPTags/pack.zip` and the folder `assets/smptags/` to `pack.sources`.
4. In CustomNameplates' `configs/nameplate.yml`, change `%np_tag-image%` to `%smptags_image%`. Tags
   without an animation look the same as before.
5. In its `config.yml`, add `"%smptags_image%": 2` to `placeholder-refresh-interval`, to move them ten
   times per second instead of twenty. That is about 1 KB per second for each tag in sight.

| In the `.json` | Meaning |
|---|---|
| `height`, `ascent` | The ones in the `.yml` of the tag |
| `columns` | How many drawings each row of the images has |
| `images` | The `count` of drawings of `left`, `middle` and `right` |
| `frames` | For each number of repetitions of the middle, one list per tick with the drawing of each part, from left to right |

A name that needs more repetitions than `frames` has gets the normal image.

Over the heads the server changes the text. In the menu that is not possible, so each letter has every
moment of its drawing and the shader in `pack.zip`, `assets/minecraft/shaders/core/text.vsh`, shows one
at a time. It only affects letters with a color that nothing else should use, `#03d800` to `#03dfff`,
and only in menus. Check it again when the server moves to another version of Minecraft, and use
`menu.animated: false` if it fails or if another pack changes that file. Animations move in the menu
if they last 64 ticks and their images are 16 or 32 pixels tall and up to 32 wide.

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

While the pack has those buttons, keep `menu.transparent-button-sides: true`. Then `invisible-gaps`
can be turned on and off with `/tags reload`, without changing the pack.

Every button of the game is then one pixel narrower on each side while playing on the server.

## Development

| Command | What it does |
|---|---|
| `./gradlew build` | Compiles, runs the tests and creates the jar |
| `./gradlew test` | Runs only the tests |
