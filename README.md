<p align="center">
  <img src="assets/manna-logo.webp" width="150" alt="Manna logo">
</p>

<h1 align="center">Manna</h1>

<p align="center">
  Airdrops for Paper: a crate falls from the sky, lands, opens and hands out its loot one item at a time,
  so client-side stealer mods cannot empty it in a single tick.
</p>

<p align="center">
  <a href="https://github.com/MrRoxandi/Manna/actions/workflows/build.yml"><img alt="Build" src="https://github.com/MrRoxandi/Manna/actions/workflows/build.yml/badge.svg"></a>
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/badge/license-GPL--3.0--or--later-blue"></a>
  <img alt="Paper" src="https://img.shields.io/badge/Paper-1.21.4%2B%20%7C%2026.x-white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.4-7F52FF">
  <img alt="Java" src="https://img.shields.io/badge/Java-21-orange">
</p>

<p align="center">
  <a href="https://modrinth.com/plugin/3GYFHgfG">Modrinth</a> ·
  <a href="https://hangar.papermc.io/MrRoxandi/Manna">Hangar</a> ·
  <a href="https://github.com/MrRoxandi/Manna/releases">GitHub releases</a> ·
  <a href="https://github.com/MrRoxandi/Manna/wiki">Wiki</a>
</p>

> **Status:** version 0.1.0, the first release. Every change is listed in [CHANGELOG.md](CHANGELOG.md).
> Folia support is experimental: it is built and tested, but it has not run on a live Folia server yet.

## What Manna is

Manna is an airdrop plugin for Paper servers. Drop types, loot tables, schedules, conditions and
notifications are plain YAML built on [Quill](https://github.com/MrRoxandi/Quill), the configuration
and DSL library of Roxandi's plugins. A drop goes through its phases — falling, landing, unlocking,
revealing, despawning — and every phase can run actions: messages, titles, boss bars, sounds, commands
and Discord webhooks.

What it does:

- drops carried by display entities, with a virtual container protected from stealer mods;
- gradual reveal plans: steady, in waves, personal shares, with per-player take limits and anomaly flags;
- schedules by interval, time window or cron, with conditions on online players, TPS and more;
- random zones with terrain checks and fixed location pools;
- Discord webhook notifications with a live message that follows the drop;
- flares that call a drop to the player, free or paid;
- an API for addons: their own conditions, mechanics and carriers;
- up to 100 active drops within a budget of 30 ms per tick.

## Integrations

Each bridge activates when its plugin is installed. Replace the sample item, table, model and mob IDs
with IDs from your server.

| Plugin | Where to use it | Example |
| --- | --- | --- |
| PlaceholderAPI | Scoreboard line | `Active drops: %manna_active_count%` |
| MiniPlaceholders | MiniMessage text | `First drop: <manna_active:1:name>` |
| CraftEngine | Loot pool entry | `- { item: craftengine:market:ruby, amount: 2 }` |
| ItemsAdder | Loot pool entry | `- { item: itemsadder:market:ruby, amount: 2 }` |
| Nexo | Loot pool entry | `- { item: nexo:ruby, amount: 2 }` |
| Vault | Flare price / reward action | `price: 25.0` / `money{amount=50} @taker` |
| WorldEdit | File in `plugins/Manna/schematics/` | `paste_schematic{file=arena.schem, undo=true} @here` |
| RoseLoot | Loot pool entry | `- { table: roseloot:rare }` |
| BetterModel | Under `carrier` | `visual: { type: model, model: supply_crate, fallback: minecraft:barrel }` |
| RealisticSeasons | Spawn condition | `season() == 'winter'` |

This drop protects an eight-block radius with WorldGuard, spawns two MythicMobs guards and marks
the area on every connected map (BlueMap, squaremap, Dynmap and Pl3xMap):

```yaml
on:
  land:
    - 'wg_region{radius=8, flags="pvp=deny"}'
    - 'spawn_mob{mythic=CrateGuard, count=2, radius=4}'
    - 'map_marker{label=Crate, precise=false}'
```

Keep only the actions for plugins you use. Set `precise=true` to reveal the exact location.
To keep the crate locked until the guards die, set `lock_until_guards_dead: true` under `phases.landed`.

Location providers skip claims from Lands, Towny, GriefPrevention and HuskClaims by default.
Set `avoid_claims: false` to allow claimed points. WorldGuard's `manna-spawn` flag still applies.
The spawn condition `claimed()` is true if any connected claim plugin reports a claim at the landing point.

## For addon authors

```kotlin
repositories { mavenCentral() }
dependencies { compileOnly("io.github.mrroxandi.manna:manna-api:0.1.0") }
```

See the [addon guide](https://github.com/MrRoxandi/Manna/wiki/Addon-Development) and the
[example](examples/addon-example/README.md).

## Modules

| Module                     | Purpose                                                                    |
| -------------------------- | -------------------------------------------------------------------------- |
| `manna-api`                | Public API for addons and bridges: services, registries, events, providers |
| `manna-engine`             | Pure Kotlin: phase machine, schedules, loot, reveal plans, location choice |
| `manna-discord`            | Discord webhooks: queue, rate limits, retries, message edits               |
| `manna-core`               | The Paper runtime: drops in the world, storage, commands, localization     |
| `manna-claims`             | Claim protection shared by the runtime and land claim bridges             |
| `manna-plugin`             | The plugin jar and its built-in content                                    |
| `manna-testkit`            | Fake worlds, terrain, players and webhook server for tests                 |
| `manna-architecture-tests` | Architecture rules checked on every build                                  |
| `manna-benchmarks`         | JMH benchmarks of the engine, not published                                |

## Requirements

- Paper 1.21.4 or newer 1.21, or Paper 26.x
- Java 21 for 1.21, Java 25 for 26.x
- Storage: SQLite out of the box, or MariaDB / PostgreSQL

## Installation

1. Download the jar from [Modrinth](https://modrinth.com/plugin/3GYFHgfG), [Hangar](https://hangar.papermc.io/MrRoxandi/Manna) or
   [GitHub releases](https://github.com/MrRoxandi/Manna/releases) and put it into `plugins/` of a Paper server.
2. Start the server once. Manna downloads its libraries on the first start (the server needs internet access for it), copies its
   built-in content into `plugins/Manna/` and creates `data.db`.
3. Edit the files in `plugins/Manna/` and run `/manna validate`, then `/manna reload`.

## Quick start

The built-in content has four drop types — `common`, `rare`, `legendary` and `storm` — built on the
`sky_crate` template, with loot tables, the `steady` and `tense` reveal plans and the `wilds` area.

```text
/manna start common here        # a crate falls where you stand
/manna start legendary at 0 80 0 --now
/manna list
/manna stop all
```

The built-in types remove a drop when fewer than two players are online. To try the plugin alone, delete the
`when: "online < 2"` rule in `plugins/Manna/drops/templates/sky_crate.yml` and run `/manna reload`.

The schedule `evening` is off (`enabled: false`); enable it after you have checked the types and the points.
Types, loot, schedules and messages are YAML files in `plugins/Manna/`; the files of the built-in content
are commented and are the best reference: [`manna-plugin/src/main/resources/content`](manna-plugin/src/main/resources/content).

## Commands

| Command | Permission |
| --- | --- |
| `/manna start <type> [here \| at <x y z> [world] \| near <player>] [--now] [--force]` | `manna.admin.start` |
| `/manna stop <id \| all> [--keep-loot]` | `manna.admin.stop` |
| `/manna list`, `/manna packs`, `/manna info <id>`, `/manna tp <id>` | `manna.admin.list` |
| `/manna schedule list \| pause \| resume \| skip \| next <id>` | `manna.admin.schedule` |
| `/manna points add \| remove \| list \| show <pool>` | `manna.admin.points` |
| `/manna loot roll <table> [N]`, `/manna loot from-chest <table> [pool]` | `manna.admin.loot` |
| `/manna flare give <player> <flare> [amount]` | `manna.admin.flare` |
| `/manna validate`, `/manna reload` | `manna.admin.reload` |
| `/manna restart-at <HH:mm \| 30m \| cancel>` | `manna.admin.restart` |
| `/manna log <id>`, `/manna log player <name> [days]` | `manna.admin.log` |
| `/manna debug <id>`, `/manna debug perf` | `manna.admin.debug` |
| `/manna next`, `/manna notify on \| off` | `manna.player` |

`manna.admin.*` belongs to operators by default; `manna.player` belongs to everybody. `--force` skips the
conditions of a type but never `limits.max_active`. A drop keeps the type it was born with when you reload.

## Content packs

Copy [winter](examples/packs/winter) to `plugins/Manna/packs/winter` on a server with RealisticSeasons
and the bundled `wilds` location. Run `/manna validate`, then `/manna reload`. `/manna packs` lists loaded
packs in patch order. Use quotes around a prefixed id, for example `/manna start "winter:frost"`.

An unprefixed reference looks in its own pack before the root. A file under `patches/drops/common.yml`
modifies the root drop; `patches/winter/drops/frost.yml` targets another pack. Lower priorities apply first.
A missing `requires` dependency reports `QL-CFG-040` and leaves the previous snapshot active on reload.

## Loot delivery

Set `mode: personal` in a reveal plan to split whole entries evenly among players within `near_radius`
when the crate opens. Each player sees only their own share. A seeded draw assigns any remainder.
Only equal shares are supported. With `mode: scatter`, items fly out of the crate instead; use
`scatter: { spread: 8 }` to set the launch speed.

## Documentation

The [wiki](https://github.com/MrRoxandi/Manna/wiki) has the full documentation: installation, every
file of the content, schedules, integrations, recipes, migration from other plugins and the add-on API.
Its pages are written in [`wiki/`](wiki) and published from there.

- [Configuration keys](wiki/Reference-Keys.md), generated from the plugin
- [Actions and expressions](wiki/Reference-Actions.md) and [placeholders](wiki/Placeholders.md)
- [Moving from BAirDrop or AxEnvoys](wiki/Migration.md)
- [Recipes](examples/recipes): PvP, anarchy, PvE and a cron event
- [Add-on example](examples/addon-example/README.md)

## Releasing

A `v*` tag publishes the plugin. `v1.2.3` goes to the release channel: a GitHub release, `manna-api` on Maven Central,
Modrinth and Hangar. `v1.2.3-beta.1` goes to the beta channel: a GitHub prerelease, Modrinth and Hangar, with
nothing on Maven Central. Before tagging, set `mannaVersion` in `gradle.properties` to the tag without the `v` and
write the section of that version in `CHANGELOG.md`; it becomes the release notes.

A target is skipped while its settings are missing:

| Target | Secrets | Variables |
| --- | --- | --- |
| Maven Central | `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`, `SIGNING_KEY`, `SIGNING_KEY_PASSWORD` | |
| Modrinth | `MODRINTH_TOKEN` | `MODRINTH_PROJECT_ID` |
| Hangar | `HANGAR_API_TOKEN` | `HANGAR_PROJECT` |

The game versions of the uploaded jar are `mannaGameVersions` in `gradle.properties`. The pages in `wiki/` are
copied to the GitHub wiki by the `wiki` workflow on every change in `main`.

## Building

The Gradle wrapper is in the repository; Gradle provisions Java 21 when it is missing.

```bash
./gradlew build                    # compile, tests, detekt, ktlint, coverage thresholds
./gradlew :manna-plugin:shadowJar  # the plugin jar in manna-plugin/build/libs/
./gradlew :manna-plugin:runServer  # a local Paper 1.21.11 server with the plugin
./gradlew :manna-plugin:loadTest   # 100 drops with three simulated personal inventories per drop
```

The code, the configuration keys, the diagnostics and the documentation are English.

## License

Manna is licensed under the GNU General Public License v3.0 or later. See [LICENSE](LICENSE).
Copyright (C) 2026 Roxandi.
