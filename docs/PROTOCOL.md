# Rigbeat panel protocol

Rigbeat turns an Android phone into a sensor panel for a PC. The PC host (the CPUSTATS tray app) does
all the work over adb. The phone only draws what the host describes, so the app does not know what a
CPU, GPU or any other sensor is. A new sensor is a host change only.

The panel is designed for **landscape**. Portrait is supported for hosts that ask for it.

## Transport

- The host listens on `127.0.0.1:47280` (TCP).
- For every adb device, USB or wireless, the host runs `adb -s <serial> reverse tcp:47280 tcp:47280`.
  The phone app then connects to `127.0.0.1:47280` on the phone, and adb carries the stream to the PC.
- Any number of phones connect to the same listener. Every phone receives the same stream.
- Messages are UTF-8 JSON objects, one per line (`\n`). Unknown message types and unknown fields
  are ignored, so either side can add fields without breaking the other.

## Launch

When a device appears in `adb devices`, the host:

1. installs or updates the panel APK if the bundled one is newer (`pm path`, `install -r`)
2. runs `reverse tcp:47280 tcp:47280`
3. keeps the screen on while powered: `svc power stayon usb` (USB) or `svc power stayon true` (Wi-Fi)
4. wakes the screen: `input keyevent KEYCODE_WAKEUP`
5. starts the panel:
   `am start -n com.rigbeat.panel/.PanelActivity --es rigbeat.serial <serial> --ei rigbeat.port 47280`

`am start` from the adb shell is not subject to Android's background activity launch limits. A panel
that is not in front has no connection, so the host sees it is gone and brings it back.

## Host → phone

### `hello`

Sent first on every connection.

```json
{"type":"hello","protocol":1,"host":"DESKTOP-1","app":"CPUSTATS 1.2.0"}
```

### `layout`

Sent after `hello` and whenever the layout changes. It fully describes what the panel draws.

```json
{
  "type": "layout",
  "title": "DESKTOP-1",
  "orientation": "landscape",
  "header": {"icon": "terminal", "clock": true, "status": true},
  "theme": {"background": "#05070A", "surface": "#0B0F14", "border": "#242B34", "text": "#F2F5F8",
            "muted": "#8A96A3", "accent": "#5CF06C", "accent2": "#4DD6FF",
            "warn": "#FFB547", "critical": "#FF5C5C"},
  "rows": [
    {"weight": 2.5, "tiles": [
      {"kind": "card", "id": "cpu.load", "label": "CPU", "icon": "cpu", "caption": "cpu.name",
       "unit": "%", "subLabel": "UTILIZATION", "chart": true, "warn": 85, "critical": 95,
       "stats": [
         {"label": "TEMP", "id": "cpu.temp", "unit": "°C", "icon": "temp", "warn": 80, "critical": 90},
         {"label": "CLOCK", "id": "cpu.clock", "unit": "GHz", "icon": "pulse", "scale": 0.001, "decimals": 2}]}]},
    {"weight": 1.2, "tiles": [
      {"kind": "meter", "id": "ram.load", "label": "RAM", "icon": "ram", "unit": "%",
       "detail": {"id": "ram.used", "of": "ram.total", "unit": "GB", "decimals": 1}},
      {"kind": "io", "label": "NETWORK", "icon": "net", "span": 1.45,
       "rows": [{"label": "RX", "id": "net.rx", "icon": "down", "format": "bits-rate"}]},
      {"kind": "text", "id": "sys.uptime", "label": "UPTIME", "icon": "clock", "format": "duration"}]}
  ],
  "log": {"lines": 4}
}
```

| Field | Meaning |
| --- | --- |
| `orientation` | `landscape` (default, also before a layout arrives), `portrait` or `auto` (follow the sensor). |
| `header` | Top bar: `icon`, the host `title`, an ONLINE / NO DATA status and the phone's clock. |
| `theme` | Colours as `#RRGGBB` or `#AARRGGBB`. Missing colours keep the default. |
| `rows[]` | Rows of tiles, top to bottom. `weight` is the row's share of the height; `tiles[].span` is a tile's share of the width. In portrait, every tile gets its own full-width row. |
| `tiles` | Legacy flat list, packed into `columns` when `rows` is absent. |
| `log` | Shows the last `lines` log messages at the bottom. Omit it for no log. |

#### Tile kinds

| `kind` | Draws |
| --- | --- |
| `card` | Title with `icon` and `caption`, a ring gauge of `id` (`min`–`max`, `unit`, `subLabel`), a list of `stats`, and with `chart` a 60-sample area chart of `id`. |
| `meter` | Title with optional `detail` stat on the right, a large reading and a segmented bar. |
| `io` | Title and one line per `rows[]` stat: icon, label, value and its own sparkline scaled to the data. |
| `text` | Title and one large value: a string from `values.s[id]`, or a number formatted by `format`. |
| `gauge`, `bar`, `value`, `chart` | Older simple tiles. Unknown kinds draw as `value`. |

Common tile fields: `id`, `label`, `icon`, `caption` (key in `values.s`), `unit`, `min`, `max`,
`warn`, `critical` (readings change colour past them), `accent`, `decimals`, `format`, `scale`, `span`.

#### Detail views

Tapping a tile opens it full screen. `more` holds extra stats shown only there, and `parts` adds panels:

| `parts[].type` | Panel |
| --- | --- |
| `bars` | One equaliser bar per core: ids `prefix` + 0..`count`-1 (and `clockPrefix`), with the overall chart faded behind. |
| `meters` | One segmented bar per `items[]` stat, as `value / of`. Used for drives and memory. |
| `info` | Text facts. Each item's `id` is a key in `values.s`; items without a value are hidden. |
| `apps` | The busiest applications from the `apps` message. |

A tile's key is its `id`, or its `label` when it has none. A double tap on a tile opens its view, so a stray touch does
nothing. A two-finger pinch or a double tap goes back; a single tap never does, and the view closes by itself after a while.

#### Stats

`stats`, `rows` and `detail` hold stats: `{label, id, unit, icon, scale, decimals, format, warn, critical, of}`.
`of` names a second id and draws `value / total` (`16.8 / 31.5 GB`). `scale` multiplies the value
before display (MHz → GHz is `0.001`).

#### Formats

| `format` | Input | Draws |
| --- | --- | --- |
| `bytes-rate` | bytes per second | `2.18 GB/s`, `371 KB/s` |
| `bits-rate` | bits per second | `119 Mb/s`, `24.3 Kb/s` |
| `duration` | seconds | `12d 04h 37m`, `4h 37m 12s` |
| *(none)* | number | `scale`, `decimals` and `unit` |

#### Icons

`cpu`, `gpu`, `ram`, `disk`, `net`, `temp`, `pulse`, `bolt`, `clock`, `up`, `down`, `terminal`.
They are drawn on the phone; an unknown name draws nothing.

### `values`

Sent about once a second. `null` means the reading is unavailable and draws as a dash.

```json
{"type":"values","t":1765480000000,"v":{"cpu.temp":48,"cpu.load":12,"gpu.temp":null},
 "s":{"cpu.name":"Intel Core Ultra 7 265K"}}
```

A panel that hears nothing for 5 seconds treats the host as gone and reconnects. The header shows
NO DATA when values stop arriving but the connection stays open.

#### Physical disk activity

A disk tile with `"diskDetails":true` opens the physical disk cards. The host includes a
`disks` object in `values` on the dashboard and on the disk detail screen, so the panel can
build history before the detail opens. Its timestamp is the disk sampling time and can repeat
across telemetry packets.

```json
{"type":"values","t":1765480000100,"v":{"disk.read":5800000,"disk.write":2300000},"disks":{"t":1765480000000,"items":[{"id":"0 C:","name":"Disk 0 (C:)","active":37.8,"read":5800000,"write":2300000}]}}
```

`active` is the percentage of the sampling interval the device was busy with I/O, from 0
to 100. `read` and `write` are bytes per second. A missing counter is represented by
`null`. Disks are keyed by `id` for the duration of their reported presence.

### `log`

One line of the event log. The host sends its recent lines when a panel connects, then new ones as
they happen.

```json
{"type":"log","t":1765480000000,"level":"WARN","src":"cpu","msg":"CPU temperature 88°C (limit 85)"}
```

`level` is `INFO` (green), `WARN` (amber) or `ERROR` (red).

When Top apps is enabled, the host emits one `INFO` line with source `apps` on a change of CPU leader.
The line includes the new leader's name, CPU, available RAM usage and process count. Repeated samples
of the same leader and samples with no CPU activity produce no additional line.

### `apps`

Apps ranked by combined CPU use, then resident memory. Processes with the same executable name
form one entry, and background programs can appear alongside desktop apps. The dashboard shows
up to three icons beside the log, with the busiest in the middle. Tapping the strip opens Top apps
(`{"type":"view","screen":"detail","tile":"@apps"}`). The host supplies up to 64 apps to that
view, and the panel fits the ranking to the available screen area. The
dashboard and CPU detail receive the five highest ranks.

```json
{"type":"apps","items":[{"name":"chrome","cpu":12.5,"memoryBytes":450000000,"processCount":8,"icon":"<base64 PNG>"},{"name":"Code","cpu":0,"memoryBytes":110000000,"processCount":3}]}
```

CPU is a percentage of total machine capacity. Quiet apps stay eligible. CPU and RAM totals
include the readings the host can access. `memoryBytes` sums resident memory and may count shared
pages in more than one process. Missing readings display a dash. A missing `icon` is drawn as
the first letter of the name. The panel also groups the individual PID readings from CPUSTATS 1.2.8.

### `game`

Sent when a game starts and when it ends. `name` is absent when no game is running. `icon` is a base64 PNG shown large
and faded behind the FPS and frame-pacing detail views.

```json
{"type":"game","name":"Cyberpunk 2077","icon":"<base64 PNG>"}
```

### `command`

```json
{"type":"command","name":"identify"}
```

| `name` | Effect |
| --- | --- |
| `identify` | Shows the phone's model and serial for 5 seconds, to tell panels apart. |
| `brightness` | `value` 0.0–1.0 sets the panel brightness; a negative `value` returns to the system setting. |
| `kiosk` | Enters kiosk mode (needs device owner). |
| `release` | Leaves kiosk mode and gives up device owner, returning the phone to normal use. |

## Phone → host

### `hello`

Sent once after connecting.

```json
{"type":"hello","protocol":1,"serial":"R58M123ABC","model":"Pixel 7","manufacturer":"Google",
 "sdk":35,"app":"1.0.0","width":2400,"height":1080,"kiosk":"device-owner"}
```

`serial` is the adb serial the host passed in the launch intent, so the host can match the socket
to its adb device. `kiosk` is `device-owner` (locked task mode), `pinned` or `none`.

### `view`

Sent whenever the screen changes, and again after every reconnect. The host sends and measures only what that screen
needs: on `home` the readings of the tiles in `rows`, plus the log and app icons; on `detail` the readings, parts and
streams of that one tile. Hosts that ignore `view` keep sending everything, which still works.

```json
{"type":"view","screen":"home"}
{"type":"view","screen":"detail","tile":"cpu.load"}
```

Readings left out of a `values` message are left out of the phone's history too, so a chart simply continues when the
panel returns to the screen that shows it.

### `status`

Sent every 15 seconds.

```json
{"type":"status","battery":100,"charging":true,"batteryTemp":31.5,"kiosk":"device-owner"}
```

## Idle pause

While the PC has had no keyboard or mouse input for the configured time (and no game is running) the host sends
`{"type":"command","name":"pause"}`, then puts each phone to sleep with `KEYCODE_SLEEP`. A paused panel stops holding
its screen on and stops re-waking it, and the host does not relaunch it. On the next PC input the host sends
`{"type":"command","name":"resume"}` if a connection exists and relaunches the panel (which wakes the screen).

## Control screen

A layout with `"controls": true` makes the host name in the header respond to a double tap. It opens a screen with brightness, the
sections to show (`sections`: `key`, `label`, `on`), media and capture keys and program shortcuts (`media: true`,
`shortcuts`: `id`, `label`), and PC power (`power: true`). The phone sends:

| Message | Meaning |
|---|---|
| `{"type":"brightness","value":0.05..1}` (`-1` = system) | Set this phone's brightness |
| `{"type":"feature","key":"cpu","on":false}` | Show or hide a section on all panels |
| `{"type":"action","id":"media.playpause"}` | Media/capture key: `media.playpause/next/prev/volup/voldown/mute`, `key.screenshot/snip/record/replay/gamebar/desktop/taskview`, or `shortcut.N` |
| `{"type":"action","id":"power.lock"}` | `power.lock`, `power.sleep`, `power.restart`, `power.shutdown`, `power.cancel` |

The host answers an action with `{"type":"command","name":"notice","text":"..."}`. Restart and shut down never act at
once: the host starts a delayed system command (10 s on Windows) and sends
`{"type":"command","name":"power","action":"restart"|"shutdown","value":seconds}` so every panel shows a countdown with
a cancel button. Media actions and power actions are each allowed or refused by the PC's settings; power is off by
default.

## Kiosk mode

The host provisions kiosk mode on request with:

```sh
adb -s <serial> shell dpm set-device-owner com.rigbeat.panel/.KioskAdminReceiver
```

Android only allows this on a phone with no accounts, which usually means a factory-reset spare.
As device owner the panel runs in lock task mode: no status bar, notifications, Home, Recents or
lock screen, and it is the phone's Home app, so it is what the phone shows after a reboot.

To undo it without the host's socket, for example if the host app is gone:

```sh
adb shell am broadcast -a com.rigbeat.panel.action.RELEASE -n com.rigbeat.panel/.ControlReceiver
```

The receiver needs `android.permission.DUMP`, which the adb shell has and normal apps do not.

## Compact panel

A layout with `"compact": true` draws only its `compact` tiles (CPU, RAM, GPU) as large tick-ring gauges. Each tile's `id`
is the load, `rows` are the lines under the number (a stat with an empty `label` shows its `icon` instead) and `stats`
are the two readings in the strip below. A tile with `"kind": "fps"` is drawn as a banner with the running game's icon,
name and the `fps` reading; the host only sends it while a game runs. The colours come from `theme`. The mode has no
detail views and only the PC can switch it on or off.
