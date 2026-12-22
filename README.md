# Drimtim SMP plugins

Custom Paper plugins for the Drimtim SMP server. Each folder is an independent Gradle
project with its own wrapper, version and README.

| Folder | Plugin | What it does |
|---|---|---|
| [`smp_invites`](smp_invites) | SMPInvites | Invite-only access where players bring in their own friends |

## Building a plugin

You need JDK 25. From the plugin's folder:

```
./gradlew build
```

On Windows PowerShell use `.\gradlew.bat build`. The jar ends up in `build/libs`.

## Adding a plugin

Create a folder in `snake_case` with its own `settings.gradle.kts`, and add it to the
table above.
