# Drimtim SMP plugins

Custom Paper plugins for the Drimtim SMP server. Each folder is an independent Gradle
project with its own wrapper, version and README.

| Folder | Plugin | What it does |
|---|---|---|
| [`smp_invites`](smp_invites) | SMPInvites | Invite-only access where players bring in their own friends |
| [`smp_pack`](smp_pack) | SMPPack | Asks for the resource pack before players enter, and lets in only those who load it |
| [`smp_chat_colors`](smp_chat_colors) | SMPChatColors | Lets chosen players write in colors when the chat plugin removes them |
| [`smp_invsee`](smp_invsee) | SMPInvSee | Lays out SunLight's `/invsee` like the real inventory, view only without a permission |
| [`smp_pets`](smp_pets) | SMPPets | Pets with BetterModel models that players unlock by collecting fragments |
| [`smp_tags`](smp_tags) | SMPTags | A menu to preview, buy and equip CustomNameplates tags |
| [`mcnet_plugin`](mcnet_plugin) | Mcnet | Brings `/mcnet status`, `/mcnet update` and the restart countdown of mcnet-launcher into the game |
| [`smp_hotplug`](smp_hotplug) | SMPHotplug | Loads, removes and reloads plugins without restarting the server |

## Building a plugin

You need JDK 25. From the plugin's folder:

```
./gradlew build
```

On Windows PowerShell use `.\gradlew.bat build`. The jar ends up in `build/libs`.

## Adding a plugin

Create a folder in `snake_case` with its own `settings.gradle.kts`, and add it to the
table above.
