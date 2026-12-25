# Drimtim SMP plugins

Custom Paper plugins for the Drimtim SMP server. Each folder is an independent Gradle
project with its own wrapper, version and README.

| Folder | Plugin | What it does |
|---|---|---|
| [`smp_invites`](smp_invites) | SMPInvites | Invite-only access where players bring in their own friends |
| [`smp_pack`](smp_pack) | SMPPack | Placeholder that tells who has the server's resource pack loaded, and protection while it loads |
| [`smp_chat_colors`](smp_chat_colors) | SMPChatColors | Lets chosen players write in colors when the chat plugin removes them |
| [`mcnet_plugin`](mcnet_plugin) | Mcnet | Updates the server from its mcnet network with `/mcnet update`, through mcnet-launcher or on its own |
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
