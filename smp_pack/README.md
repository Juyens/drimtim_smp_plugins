# SMPPack

Tells other plugins who has the server's resource pack loaded, so players without it can be
shown plain text instead of broken icons. It also keeps players safe while the pack loads.

Requires Paper 26.2 and PlaceholderAPI. It does not send the pack: any plugin or
`server.properties` can do that.

## Placeholder

| Placeholder | Value |
|---|---|
| `%smppack_loaded%` | `yes` once the client has the pack in use, `no` before that or without it |

## Using it in TAB

Header and footer, with the design without the pack last:

```yaml
header-footer:
  designs:
    pack:
      display-condition: '%smppack_loaded%=yes'
      header: ...
    default:
      header: ...
```

The tab list shows everyone the same names, so anything inside them has to check who is
looking. Define a condition on the viewer and use it as `%rel_condition:pack-ping%`:

```yaml
conditions:
  pack-ping:
    conditions:
    - '%viewer:smppack_loaded%=yes'
    true: ' &e%ping%'
    false: ''
```

## Protection while joining

A pack sent after joining freezes the player's game while it loads, and mobs do not wait. From
the moment a player joins until the pack is loaded, declined or fails, they take no damage, deal
none and mobs ignore them. The void and `/kill` still work.

It lasts `join-protection.max-seconds` at most, 30 by default, for clients that never answer. Set
it to `0` if the server does not send a pack, or players would wait that long to be able to fight.

## Messages

`config.yml` holds what is sent, once per session, to players who decline the pack or fail to
load it. There is no button to ask again: once a player declines, the game remembers it for
that server and refuses the pack by itself until they enable it in their server list.
