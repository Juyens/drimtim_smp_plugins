# SMPChatColors

Lets chosen players write in colors in the chat, also when the chat plugin removes them, as
SunLight does.

Requires Paper 26.2. It does not format the chat: any plugin that listens to Paper's chat event
after it keeps doing that.

## Writing in colors

| What you write | What it does |
|---|---|
| `&a`, `&c`, `&l`... | The usual color and style codes |
| `&#A8161D` | Any color |
| `<green>`, `<#A8161D>`, `<bold>`, `<gradient:red:blue>`, `<rainbow>` | [MiniMessage](https://docs.papermc.io/adventure/minimessage/format) |

Tags that do more than change the look, such as clicks and hovers, are removed.

A symbol at the start of the message that chooses a channel, such as `#`, works before or after the
colors.

Private messages are not covered: SunLight removes their colors in another way.

Messages with colors but no text are not sent.

## Permission

| Permission | Who has it | What it allows |
|---|---|---|
| `smpchatcolors.use` | Operators | Writing in colors |

## How it works

SunLight cleans the message first and formats it later, at the priority of
`Global.Chat-Event-Priority`, `HIGH` by default. This plugin reads what the player typed and puts
the colors back in between, at `LOW`. It does not touch SunLight, so either can be updated alone.
