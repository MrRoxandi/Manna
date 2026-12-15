# Manna

Manna is an airdrop plugin for Paper servers. A drop falls from the sky, lands, is opened by players and hands out
its loot step by step, so that stealer mods cannot empty the crate in one tick. Everything is described in YAML:
drop types, loot, schedules, conditions, notifications and Discord messages.

## Highlights

- Crates carried by display entities, with a **virtual container** that hoppers, pistons and explosions cannot touch.
- **Gradual reveal plans**: steady, in waves, per-player shares, with take limits and anomaly flags.
- **Schedules** by interval, time window or cron, with conditions on online players, TPS, time, weather and more.
- **Random areas** with terrain checks, fixed point pools, pregenerated points and land claim checks.
- **Discord webhooks** with a live message that follows the drop.
- **Flares** that call a drop to the player, free or paid with Vault.
- Up to **100 active drops** within a budget of 30 ms per tick.
- A public **API** for addons: your own conditions, mechanics and carriers.

## Where to start

| I want to... | Read |
| --- | --- |
| install the plugin | [[Installation]] and [[Quick Start|Quick-Start]] |
| understand the life of a drop | [[How Drops Work|How-Drops-Work]] |
| write my own drop type | [[Drop Types|Drop-Types]], [[Loot Tables|Loot-Tables]], [[Reveal Plans|Reveal-Plans]] |
| make drops fall on a timetable | [[Schedules]] and [[Locations]] |
| announce drops in chat and Discord | [[Notifications]] and [[Discord]] |
| see ready-made setups | [[Recipes]] |
| move from another plugin | [[Migration]] |
| write an addon | [[Addon Development|Addon-Development]] |
| look up a key, mechanic or function | [[Reference-Keys]] and [[Reference-Actions]] |
| fix a problem | [[FAQ]] and [[Diagnostics]] |

## Requirements

- Paper 1.21.4 or a newer 1.21 release, or Paper 26.x
- Java 21 for 1.21, Java 25 for 26.x
- Storage: SQLite out of the box, or MariaDB / PostgreSQL

Folia loading is enabled but marked experimental; see [[Performance and Folia|Performance-and-Folia]].

Manna is built on [Quill](https://github.com/MrRoxandi/Quill), the configuration and DSL library of the same author.
Source code and issues: [github.com/MrRoxandi/Manna](https://github.com/MrRoxandi/Manna).
