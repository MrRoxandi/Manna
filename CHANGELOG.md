# Changelog

All notable changes to Manna are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[semantic versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- Repository scaffolding: the Gradle modules `manna-api`, `manna-engine`, `manna-discord`, `manna-core`,
  `manna-plugin`, `manna-testkit`, `manna-architecture-tests` and `manna-benchmarks`, and build-logic with
  the `manna.kotlin`, `manna.test` and `manna.coverage` convention plugins, detekt and ktlint.
- Supported servers: Paper 1.21.4+ and 26.x. The plugin is compiled against Paper 1.21.4 to Java 21
  bytecode; a CI job also compiles it against the latest Paper 26.x on Java 25.
- Dependencies: Kotlin 2.5.0, Quill 0.1.1 from Maven Central and cloud for commands.
- Storage dependencies, loaded through the Paper library loader: the Exposed DSL over HikariCP, with
  SQLite by default and MariaDB or PostgreSQL by configuration.
- `manna-plugin` builds a shaded jar with Quill, snakeyaml-engine, JEXL and cloud relocated under
  `dev.roxandi.manna.libs`, and starts a local Paper 1.21.11 server with `runServer`.
- `paper-plugin.yml`: the plugin name, version injected from Gradle and `api-version: '1.21.4'`, plus a
  loader that supplies the Kotlin stdlib and the storage stack through the Paper library loader. A minimal
  bootstrap logs `Manna <version> enabled` when the plugin enables.
- Smoke tests in every module with a test source set, so the build catches a broken module classpath.
- Dependabot leaves the Paper API versions alone: they define the supported game versions.
- Coverage thresholds per module in `gradle/coverage-thresholds.toml`; `checkCoverageConfig` fails when a
  module with code has no tests.
- Konsist architecture tests enforce the module boundaries: no Paper API in the engine and discord modules,
  no direct YAML or expression engine use, plugin APIs only in bridge modules, no CraftBukkit or NMS,
  clock and randomness only through their abstractions, scheduling only through `PaperDropScheduler`,
  HTTP only in the discord module, KDoc on the public API, no mutable global state and no `runtime`
  imports from `domain` code.
- GitHub Actions: lint, tests, architecture tests, coverage with a pull-request comment, build and the
  plugin jar as an artifact; Dependabot for Gradle and GitHub Actions.
- `LICENSE` (GPL-3.0-or-later), README, changelog, `CODEOWNERS` and editor configuration.
- English reference configs in `docs/examples/`: drops and a template, loot tables, reveal plans, schedules,
  locations, notifications, a flare, `config.yml` and `lang/en.yml`. They are the fixtures the tests load
  and the source of the built-in content.
- `manna-testkit`: fake terrain with heights, biomes and fluids by coordinate; a fake world with players,
  time and weather; and a fake Discord webhook server on `com.sun.net.httpserver` with the 200, 204, 429,
  500 and disconnect scenarios that records every request and body. The testkit also loads `docs/examples`
  through Quill's `FixtureLoader` and ships a copy of those files; the `syncExamples` task fails when the
  copy drifts from the source.
- `manna-api`: the public surface for addons and bridges — the value types `DropId`, `DropTypeId`, `Phase`,
  `EndReason` and `Rarity`; the `MannaService` entry point published through the Bukkit services manager;
  the registries `Carriers`, `Containers`, `LocationProviders`, `ItemProviders` and `LootProviders` that
  reject a duplicate id; the bridge interfaces of ARCHITECTURE section 10; the seven drop events
  (`MannaDropScheduleEvent`, `MannaDropSpawnEvent`, `MannaDropPhaseEvent`, `MannaLootRollEvent`,
  `MannaLootRevealEvent`, `MannaLootTakeEvent`, `MannaDropEndEvent`), cancellable where a listener may veto
  a creation, a spawn or a take; and the `DropScheduler` contract.
- `manna-core`: `MannaBootstrap` runs the enable and disable steps of ARCHITECTURE section 3 in order, with
  empty bodies until their tasks land, registers the service and its registries on enable and withdraws them
  on disable. `MannaPlugin` now only delegates to it.

### Changed

- MockBukkit is pinned to 4.40.0, the build compiled against Paper API 1.21.4. Newer builds refuse to start
  against the compile target and need a newer Paper API on the test classpath.

[Unreleased]: https://github.com/MrRoxandi/Manna/commits/main
