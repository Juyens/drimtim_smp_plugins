# SMPInvites

Makes a Paper 26.2 server invite-only and lets the players do the inviting. Everyone gets
3 invites by default.

- Sending an invite lets that person in and reserves one of your invites.
- When they join for the first time, the invite is used for good.
- Until then you can cancel it and get it back.

## Installing

1. Copy `SMPInvites-<version>.jar` to `plugins/` and restart the server.
2. Let the first players in from the console with `invites add <player>`. Operators can
   already join.

Leave the vanilla whitelist off (`white-list=false`), or players will need to be on both.

## Commands

| Command | Permission | Default |
|---|---|---|
| `/invite <player>` | `smpinvites.use` | everyone |
| `/invite cancel <player>` | `smpinvites.use` | everyone |
| `/invite list` | `smpinvites.use` | everyone |
| `/invites add <player>` | `smpinvites.admin.add` | op |
| `/invites remove <player>` | `smpinvites.admin.remove` | op |
| `/invites give <player> <amount>` | `smpinvites.admin.give` | op |
| `/invites tree [player] [page]` | `smpinvites.admin.tree` | op |
| `/invites roots [page]` | `smpinvites.admin.tree` | op |
| `/invites reload` | `smpinvites.admin.reload` | op |

`smpinvites.admin` grants all the admin ones. `/invites` also works from the console.

`tree` shows who someone invited, and names can be clicked to open their own tree. `roots`
lists the people who were added without an invite, which is where each tree starts:

```
[✧] Tree of Juyens: 7 invited [↑ Staff]
├ Juan
│ ├ Pedro [+1]
│ └ Diego (pending)
├ Ana
│ └ Sofia
└ Luis
```

`remove` revokes access and kicks the player, but the people they invited stay. A member
can invite them again, so ban whoever should never come back. Operators can always join
while `access.allow-operators` is on.

## Configuration

`config.yml` has the rules and the tree's appearance, and `messages.yml` has every text,
including the prefix. Both are documented inside and are applied with `/invites reload`.
If a file has a syntax error, the previous configuration stays active.

Members are stored in `invites.db` (SQLite). To back it up, stop the server and copy it.

## Security

- **If in doubt, nobody gets in.** Players are turned away when their invite can't be
  checked, and everyone is if the database can't be opened.
- **Text from players is never interpreted.** Names are validated, reach the database as
  statement parameters and are shown as plain text.
- **Staff actions are logged** to the console with who did them.

In offline mode a name proves nothing by itself, so an authentication plugin such as
LibreLogin is required. It is also what stops someone from running commands as another
member before logging in. One limit remains: an invite is used when that name first
connects, before it registers a password. Someone who knows an invited name could connect
first and claim it. If that happens, run `/invites remove`, delete the account in the
authentication plugin and invite the person again.

## Development

| Command | What it does |
|---|---|
| `./gradlew build` | Compiles, runs the tests and creates the jar |
| `./gradlew test` | Runs only the tests |
| `./gradlew runServer` | Starts a test server in `run/` with the plugin installed |

The code is in `dev.drimtim.smpinvites`:

| Package | Contents |
|---|---|
| `invite` | The rules, independent from commands and events |
| `storage` | SQLite access and the thread it runs on |
| `access` | Who can join |
| `command` | `/invite`, `/invites` and how the tree is drawn |
| `tree` | Builds and pages the tree |
| `config` | Typed settings and messages |

All database work runs on a single thread. That keeps it off the main thread, and means
two commands at the same time can't spend the same invite.
