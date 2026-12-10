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

> **Status:** in development, there is no release yet. Every change is listed in [CHANGELOG.md](CHANGELOG.md).

## What Manna is

Manna is an airdrop plugin for Paper servers. Drop types, loot tables, schedules, conditions and
notifications are plain YAML built on [Quill](https://github.com/MrRoxandi/Quill), the configuration
and DSL library of Roxandi's plugins. A drop goes through its phases — falling, landing, unlocking,
revealing, despawning — and every phase can run actions: messages, titles, boss bars, sounds, commands
and Discord webhooks.

Planned for the first releases:

- drops carried by display entities, with a virtual container protected from stealer mods;
- gradual reveal plans: steady, in waves, with per-player take limits;
- schedules by interval, time window or cron, with conditions on online players, TPS and more;
- random zones with terrain checks and fixed location pools;
- Discord webhook notifications with a live message that follows the drop;
- flares that call a drop to the player;
- up to 100 active drops within a budget of 30 ms per tick.

## Integrations

Integrations live in their own `manna-bridge-*` modules and turn on only when the other plugin is
installed: PlaceholderAPI, MiniPlaceholders, WorldGuard, CraftEngine, BetterModel, RoseLoot, MythicMobs,
RealisticSeasons, web maps (BlueMap, squaremap, dynmap, Pl3xMap), land claims, Nexo, ItemsAdder, Vault and
WorldEdit.

## Modules

| Module                     | Purpose                                                                    |
| -------------------------- | -------------------------------------------------------------------------- |
| `manna-api`                | Public API for addons and bridges: services, registries, events, providers |
| `manna-engine`             | Pure Kotlin: phase machine, schedules, loot, reveal plans, location choice |
| `manna-discord`            | Discord webhooks: queue, rate limits, retries, message edits               |
| `manna-core`               | The Paper runtime: drops in the world, storage, commands, localization     |
| `manna-plugin`             | The plugin jar and its built-in content                                    |
| `manna-testkit`            | Fake worlds, terrain, players and webhook server for tests                 |
| `manna-architecture-tests` | Architecture rules checked on every build                                  |
| `manna-benchmarks`         | JMH benchmarks of the engine, not published                                |

## Requirements

- Paper 1.21.4 or newer 1.21, or Paper 26.x
- Java 21 for 1.21, Java 25 for 26.x
- Storage: SQLite out of the box, or MariaDB / PostgreSQL

## Building

The Gradle wrapper is in the repository; Gradle provisions Java 21 when it is missing.

```bash
./gradlew build                    # compile, tests, detekt, ktlint, coverage thresholds
./gradlew :manna-plugin:shadowJar  # the plugin jar in manna-plugin/build/libs/
./gradlew :manna-plugin:runServer  # a local Paper 1.21.11 server with the plugin
```

The code, the configuration keys, the diagnostics and the documentation are English.

## License

Manna is licensed under the GNU General Public License v3.0 or later. See [LICENSE](LICENSE).
Copyright (C) 2026 Roxandi.
