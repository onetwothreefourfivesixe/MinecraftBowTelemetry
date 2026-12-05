# Minecraft Bow Telemetry

A client-side Minecraft Forge mod that records bow-shooting data for training a machine learning model to shoot at entities.

While you play, the mod logs where you are, where you are aiming, how far the bow is drawn, and the position, velocity and relative angle of every nearby entity. It samples up to 20 times per second and also logs each nock and release. Each session is saved as a [JSON Lines](https://jsonlines.org/) file.

It can also let a program on the same computer aim and shoot the bow, to test a trained model. The model itself is not in this repository.

## Requirements

|           | Version |
| --------- | ------- |
| Minecraft | 26.2    |
| Forge     | 65.1.0  |
| Java      | 25      |

Gradle downloads a Java 25 toolchain if you don't have one, but you need a Java 17+ install to start Gradle itself.

## Quick start

Run a development client with the mod loaded:

```sh
./gradlew runClient        # Windows: .\gradlew runClient
```

To use it in a normal Forge install, build the jar and copy `build/libs/examplemod-1.0.0.jar` into your `mods` folder:

```sh
./gradlew build
```

Then, in game:

1. Join a world with a bow and some arrows.
2. Press **O** to start recording. The first line of the HUD changes to `REC`.
3. Shoot at things.
4. Press **O** again to stop. Leaving the world also stops the recording.

Sessions are saved to `<game directory>/examplemod-telemetry/session-<yyyyMMdd-HHmmss>.jsonl`. For the development client, the game directory is `run/`.

### Controls

| Key | Action                  |
| --- | ----------------------- |
| O   | Start or stop recording |
| K   | Show or hide the HUD    |
| J   | Start or stop bow control |

You can rebind them in Options → Controls. The HUD shows your position, aim, draw state, last shot and the five nearest entities, whether or not you are recording.

## Configuration

Settings are in `config/examplemod-client.toml` inside the game directory, created on first launch.

| Setting                 | Default  | Range   | Description                                                     |
| ----------------------- | -------- | ------- | --------------------------------------------------------------- |
| `scanRadius`          | `50.0` | 1–256  | Radius, in blocks, within which entities are recorded           |
| `maxEntities`         | `64`   | 1–1024 | Maximum entities per record; the nearest are kept               |
| `sampleIntervalTicks` | `1`    | 1–200  | Take a sample every N ticks; `1` is 20 per second             |
| `livingEntitiesOnly`  | `true` |         | Set to `false` to also record arrows, dropped items and so on |
| `writeToFile`         | `true` |         | Set to `false` to use the HUD without saving data             |
| `hudEnabled`          | `true` |         | Master switch for the HUD                                       |
| `bridgePort`            | `25599` | 1024–65535 | Port on this computer where the bow control program listens |

## Bow control

Press **J** to connect to a program listening on `127.0.0.1:bridgePort`. The mod makes the connection, so the game never opens a port. Press **J** again to stop.

After every client tick the mod sends one line of JSON. `sample` has the format described below, with living entities only, and `late` counts replies that missed their tick:

```
{"late":0,"targets":[142],"sample":{"type":"sample","tick":1234,...}}
```

`targets` lists the entity IDs chosen with `/bowtarget`. It is left out if nothing was chosen.

The program answers with one line, which is applied before the next tick:

```
TICK YAW_TURN PITCH_TURN HOLD
1234 2.5 -0.8 1
```

`TICK` repeats the sample's tick, the turns are in degrees, and `HOLD` is `1` to keep the bow drawn or `0` to let go. A turn sent together with a release does not affect that arrow, because the game handles the release first.

Control only works in a single-player world that is not open to LAN, while you hold a bow in your main hand and no screen is open. It also needs **Use Item** set to **Hold** in the control settings.

### Choosing targets

`/bowtarget` tells the program what it may shoot at. Without it, the program chooses.

| Command | Effect |
| --- | --- |
| `/bowtarget look` | Target the mob or player you are looking at, up to 64 blocks away |
| `/bowtarget set <entities>` | Target a player name, a UUID or a selector, such as `@e[type=pig,distance=..30]` |
| `/bowtarget` | Show the current targets |
| `/bowtarget clear` | Let the program choose again |

- Selectors such as `@e` need cheats to be on.
- The choice is made once: mobs that spawn later are not added. It is forgotten when you leave the world.
- Only living entities count, and never yourself.
- A target must also be among the nearest `maxEntities` within `scanRadius` to be seen by the program.

## Data format

Each line is one JSON object. Every record has the same `player`, `bow` and `entities` snapshot, and `type` says why it was written:

| `type`      | Written when                                        |
| ------------- | --------------------------------------------------- |
| `sample`    | Every `sampleIntervalTicks` ticks                 |
| `nock`      | You try to start drawing a bow, even without arrows |
| `draw_stop` | You release the draw; written just before `loose` |
| `loose`     | You release the draw with ammo available            |

An example `loose` record, formatted for readability:

```json
{
  "type": "loose",
  "tick": 1841,
  "t": 1764800092050,
  "charge": 18,
  "chargePower": 0.87,
  "player": {
    "pos": [10.5, 64.0, -3.5],
    "eye": [10.5, 65.62, -3.5],
    "yaw": -88.0,
    "pitch": -4.0,
    "look": [0.997, 0.07, 0.035],
    "vel": [0.0, -0.078, 0.0],
    "speed": 0.078,
    "onGround": true,
    "sprinting": false,
    "crosshairEntity": -1
  },
  "bow": {
    "drawing": true,
    "drawTicks": 18,
    "pull": 0.9,
    "power": 0.87,
    "stage": 2,
    "hasAmmo": true,
    "held": "minecraft:bow"
  },
  "entities": [
    {
      "id": 142,
      "type": "minecraft:zombie",
      "name": "Zombie",
      "living": true,
      "pos": [28.5, 64.0, -2.0],
      "vel": [0.0, -0.078, 0.0],
      "aim": [28.5, 64.975, -2.0],
      "dist": 18.074,
      "yawTo": -85.236,
      "pitchTo": 2.045,
      "yawDelta": 2.764,
      "pitchDelta": 6.045,
      "health": 20.0,
      "maxHealth": 20.0
    }
  ]
}
```

Positions are in blocks, velocities in blocks per tick, and angles in degrees. Vectors are `[x, y, z]`. Yaw is wrapped to [-180, 180), and **negative pitch is up**. Numbers are rounded to three decimals.

### Top level

| Field           | Description                                                                                               |
| --------------- | --------------------------------------------------------------------------------------------------------- |
| `tick`        | Client ticks spent in a world since the game launched; not the world time, and not reset between sessions |
| `t`           | Wall-clock time, in Unix milliseconds                                                                     |
| `charge`      | `loose` only: ticks the bow was drawn for this shot                                                     |
| `chargePower` | `loose` only: launch power for `charge`, from 0 to 1                                                  |

### `player`

| Field                       | Description                                                                         |
| --------------------------- | ----------------------------------------------------------------------------------- |
| `pos`, `eye`            | Feet and eye positions                                                              |
| `yaw`, `pitch`          | Aim direction as angles                                                             |
| `look`                    | Aim direction as a unit vector                                                      |
| `vel`, `speed`          | Velocity and its magnitude                                                          |
| `onGround`, `sprinting` | Movement state                                                                      |
| `crosshairEntity`         | ID of the entity under the crosshair **within melee reach**, otherwise `-1` |

### `bow`

| Field         | Description                                                           |
| ------------- | --------------------------------------------------------------------- |
| `drawing`   | Whether a bow is being drawn, in either hand                          |
| `drawTicks` | Ticks drawn so far; can exceed 20                                     |
| `pull`      | `drawTicks / 20`, capped at 1                                       |
| `power`     | Launch power from 0 to 1 (see below)                                  |
| `stage`     | Bow texture shown: `0`, `1` (pull ≥ 0.65) or `2` (pull ≥ 0.9) |
| `hasAmmo`   | Whether the main hand holds a bow that has ammo available             |
| `held`      | Item ID in the main hand                                              |

Power follows vanilla's curve, with `p = drawTicks / 20`:

```text
power = min(1, (p² + 2p) / 3)
```

An arrow launches at `3 × power` blocks per tick, before vanilla's random spread.

### `entities`

Sorted nearest first. Spectators and the player are excluded.

| Field                        | Description                                                                     |
| ---------------------------- | ------------------------------------------------------------------------------- |
| `id`                       | Entity ID; use it to track an entity within a session, not across sessions      |
| `type`, `name`           | Entity type ID and display name                                                 |
| `living`                   | Whether it is a living entity                                                   |
| `pos`, `vel`             | Feet position and velocity                                                      |
| `aim`                      | Centre of the bounding box, which the distance and angles below are measured to |
| `dist`                     | Distance from the player's eye to `aim`                                       |
| `yawTo`, `pitchTo`       | Absolute angles that point straight at `aim`                                  |
| `yawDelta`, `pitchDelta` | How far the player must turn to point straight at `aim`                       |
| `health`, `maxHealth`    | Living entities only                                                            |

## Using the data for training

### Things to watch for

- **There are no hit labels.** The mod records shots, not where arrows land. A drop in a target's `health` after a `loose` is a possible signal, but it can have other causes. Setting `livingEntitiesOnly` to `false` also records arrows in flight, as long as they stay within `scanRadius`.
- **There is no intended-target label.** You have to infer the target, for example as the entity with the smallest angular offset. `crosshairEntity` won't help at bow range because it only covers melee reach.
- **The deltas are not a firing solution.** They point in a straight line at the target and ignore arrow drop and target movement. Zero deltas usually mean a miss at range.
- **Not every `loose` fires an arrow.** Vanilla cancels shots below 0.1 power, so ignore records with `charge` under 3.
- **Switching away from the bow mid-draw writes no event.** To find these abandoned draws, look for `bow.drawing` going back to `false` without a `draw_stop`.
- **Event records share a tick number with the preceding sample.** Use file order, not `tick`, to order records.
- **Entities behind walls are included.** There is no line-of-sight check.
- **Sampling continues while the game is paused.** Stop recording first, or filter out the repeated snapshots.
- **Samples can be dropped.** If the disk can't keep up, the mod discards records instead of stalling the game. The HUD and the stop message show the count.

### Loading a session

This example extracts one row per shot, taking the entity closest to the crosshair as the target. It only needs the Python standard library.

```python
import json
from pathlib import Path

def load_session(path):
    with open(path, encoding="utf-8") as f:
        for line in f:
            try:
                yield json.loads(line)
            except json.JSONDecodeError:
                break  # cut-off last line after a crash

def shots(path):
    """Yield one row per arrow fired, paired with the entity nearest the crosshair."""
    for rec in load_session(path):
        if rec["type"] != "loose" or rec["charge"] < 3 or not rec["entities"]:
            continue
        target = min(rec["entities"],
                     key=lambda e: e["yawDelta"] ** 2 + e["pitchDelta"] ** 2)
        yield {
            "tick": rec["tick"],
            "charge": rec["charge"],
            "yaw": rec["player"]["yaw"],
            "pitch": rec["player"]["pitch"],
            "target_id": target["id"],
            "target_type": target["type"],
            "dist": target["dist"],
            "yaw_delta": target["yawDelta"],
            "pitch_delta": target["pitchDelta"],
        }

for path in sorted(Path("run/examplemod-telemetry").glob("session-*.jsonl")):
    for shot in shots(path):
        print(shot)
```

## Project structure

The telemetry code is in `src/main/java/com/example/examplemod/telemetry/`:

| File                  | Purpose                                                           |
| --------------------- | ----------------------------------------------------------------- |
| `TelemetryClient`   | Registers the event listeners                                     |
| `TelemetryRecorder` | Starts and stops sessions, takes snapshots and handles bow events |
| `TelemetrySample`   | Defines a snapshot and converts it to JSON                        |
| `TelemetryWriter`   | Writes records to disk on a background thread                     |
| `TelemetryMath`     | Draw, power and angle calculations                                |
| `TelemetryHud`      | Draws the on-screen readout                                       |
| `TelemetryKeys`     | Key bindings                                                      |
| `TelemetryConfig`   | Client settings                                                   |
| `BowBridge`         | Lets a local program aim and shoot the bow                        |
| `BowTargets`        | The `/bowtarget` command                                          |

The project is built on the Forge MDK template and still uses its `examplemod` ID. `ExampleMod.java` and `Config.java` also contain the template's example block, item and settings, which the telemetry doesn't use.

To add a field to the data, add it to the `TelemetrySample` record, fill it in `TelemetryRecorder.collect()` (or `scanEntities()` for entity fields), and write it out in `TelemetrySample`'s JSON code.

## License

The mod's metadata declares it as All Rights Reserved. `LICENSE.txt` is the license for Minecraft Forge, which came with the template.
