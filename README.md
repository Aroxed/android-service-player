# Android: Foreground Service (teaching sample)

Educational app: play an MP3 from a URL using a **foreground service**, with two implementations you can compare.

## Contents

| Component | Description |
|-----------|-------------|
| `AudioForegroundService` | Minimal version: **started** FGS only, commands via `Intent`. |
| `BoundAudioForegroundService` | Extended: **bind** + API (`playStream`, stop, random seek). |
| `MainActivity` | URL field and buttons; switch modes in code (see below). |

## Requirements

- Android Studio (latest stable recommended)
- JDK 17
- Android SDK 34 (as in `app/build.gradle.kts`)

Open the project root in Android Studio, run **Sync Project with Gradle Files**, then **Run** on an emulator or device.

## Switching modes (which service is used)

In `app/src/main/java/com/example/fgsdemo/MainActivity.kt`, find:

```kotlin
private val activePlayerBackend: PlayerBackend = PlayerBackend.BOUND_WITH_API
```

- `PlayerBackend.STARTED_ONLY` — uses `AudioForegroundService` only.
- `PlayerBackend.BOUND_WITH_API` — uses `BoundAudioForegroundService` (requires `bindService`).

More detail is in the comments in `MainActivity`.

