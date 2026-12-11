# Rigbeat

Rigbeat turns a spare Android phone into a sensor panel for your PC. The phone sits next to or
inside the case, never sleeps, and shows live readings streamed by [CPUSTATS](../cpustats) over adb,
by USB or Wi-Fi. Several phones can show the panel at once.

The phone app is a renderer only. CPUSTATS sends a layout (tiles, units, ranges, colours) and then a
stream of values by id, so the app is not tied to any particular sensors or hardware.
See [docs/PROTOCOL.md](docs/PROTOCOL.md).

## How it works

1. Connect the phone to the PC with USB debugging on, or add it over Wi-Fi in
   **CPUSTATS → Settings → Phone panels**.
2. CPUSTATS installs the panel app if needed, forwards the stream with `adb reverse`, keeps the
   screen on, wakes it and opens the panel. If the panel ever closes, CPUSTATS brings it back.
3. Optional: **Lock as panel** makes the app device owner. The phone then runs only the panel, with
   no status bar, notifications, Home, Recents or lock screen, including after a reboot. Android
   allows this only on a phone with no accounts, so use a factory-reset spare. **Release** in
   CPUSTATS returns the phone to normal use.

Touches and hardware keys are ignored. If the power key turns the screen off while the phone is
charging, the panel turns it back on.

## Build

Needs the Android SDK (platform 35, build-tools) and JDK 17 or newer.

```sh
./gradlew testDebugUnitTest assembleRelease
```

The APK is `app/build/outputs/apk/release/app-release.apk`. To ship it with CPUSTATS, copy it next to
the CPUSTATS executable as `phone/rigbeat-panel.apk` and write its versionCode to
`phone/rigbeat-panel.apk.version`; CPUSTATS installs or updates phones from it.

## Recovery

If CPUSTATS is gone and a phone is locked as a panel, release it from any PC with adb:

```sh
adb shell am broadcast -a com.rigbeat.panel.action.RELEASE -n com.rigbeat.panel/.ControlReceiver
```
