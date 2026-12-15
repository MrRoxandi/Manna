# Manna addon example

A small Paper plugin that adds three things to the content of Manna:

| Addition | Used as |
| --- | --- |
| condition function | `moon_is_blue()` |
| mechanic | `confetti{amount=30} @all` |
| carrier | `carrier: { type: balloon, from_height: 20 }` |

## Build

```bash
./gradlew :addon-example:jar
```

Copy `examples/addon-example/build/libs/addon-example-*.jar` next to the Manna jar in `plugins/`.

Outside this repository, depend on the published API:

```kotlin
repositories { maven("https://jitpack.io") }
dependencies { compileOnly("com.github.MrRoxandi.Manna:manna-api:<tag>") }
```

## Use

`plugins/Manna/drops/balloon.yml`:

```yaml
config-version: 1
name: "<aqua>Balloon cargo"
tier: common
color: "#66ccff"
loot: common
reveal: steady
locations: wilds
carrier:
  type: balloon
  from_height: 20
  speed: 2/s
  parachute: { item: "minecraft:light_blue_wool", offset_y: 2.0 }
conditions:
  - "moon_is_blue()"
on:
  land:
    - "confetti{amount=40} @here"
```

`from_height` is how deep under the landing point the balloon starts, and `speed` sets how long the rise takes.
Words are known after `/manna reload` when an addon is added to a running server.
