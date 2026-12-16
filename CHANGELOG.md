# Changelog

All notable changes to Manna are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[semantic versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- The wiki: installation, every content file, schedules, integrations, recipes and the add-on API. The pages live in `wiki/` and are published to the GitHub wiki.
- Publishing of the plugin to Modrinth and Hangar from the release workflow, with a beta channel for `-beta.N` tags.

- Paper events for addons, including cancellable creation, carrier spawning, opening and loot attempts, and
  notifications for committed lifecycle steps and confirmed loot delivery.

### Changed

- Every source file starts with the copyright and license identifier lines.
- The generated guide moved from `guide/` to `wiki/`, and the recipes to `examples/recipes/`.
- Stock crates now show short, localized status hints above the model, with EN/RU messages for arrival and removal.

### Fixed

- A stock drop no longer vanishes when only one player is online. Storm requires thunder to start, but stays until
  its normal timeout or cleanup once started. Existing server YAML is not overwritten; see the wiki FAQ.

## [0.1.0] - 2026-12-15

The first release.

### Added

- Let `?` conditions of `on:` actions read the whole drop context, such as `online` or `biome`.
- Add a guide with generated key, action and expression references, placeholders, migration notes, four recipes, and `jitpack.yml` for `manna-api`.
- Add `MannaVocabulary` and `MannaExtension`: addons register condition functions, action mechanics and carriers that
  `carrier.type` may name. `CarrierType` now describes the fall of the crate; the unused `Carriers` registry is gone.
- Add the `examples/addon-example` plugin with `moon_is_blue()`, `confetti` and a `balloon` carrier.
- Keep the Quill packages of the plugin jar unrelocated, so addons compiled against `manna-api` link to them.
- Enable experimental Folia loading. Full gameplay and third-party bridge compatibility on Folia
  still need live verification.
- MCCoroutine Folia 2.23.0 behind the internal scheduler: one adapter drives Paper and Folia with the
  same public `DropScheduler`. `manna-core` owns a coroutine scope per runtime and cancels it on
  disable or reload; the Paper library loader supplies MCCoroutine and kotlinx-coroutines 1.11.0.
- One coordinator owns the active drops: everything that changes a drop goes through the global
  region thread (Paper main thread), while terrain and protection reads run in the region of the
  point and player effects run on the thread of the player.
- Per-player container views built from the authoritative drop state. A click is cancelled
  synchronously, the coordinator reserves the slot exactly once and the winner receives the item on
  their own thread; a stale confirmation changes nothing and a failed delivery returns the slot.
  Cleanup and reload close every open view.
- Binary compatibility of `manna-api`: the Kotlin binary-compatibility validator dumps the public API
  to `manna-api/api/manna-api.api` and CI runs `apiCheck` on every pull request. `manna-api` is also
  publishable (`mannaApi` publication) to the repository given by `-PmannaApiRepo`.
- The `loadTest` report lists the worst single call of each work kind next to the totals, so a tick
  spike can be attributed to `wake`, `visual`, `check` or `periodic` without a profiler.
- Regional scheduling for terrain, spawn protection checks and carrier updates. Location sampling
  reads player positions on their owner threads. Full Folia support still needs the manual game
  scenario on a real Folia server.
- Vault integration for paid flares and `money{amount=...}` rewards. Flare format 2 defaults to free.
  Reward icons now execute their actions with the player who took them.
- WorldEdit `paste_schematic` with reverse-order rollback and restart recovery. Database schema 2
  stores block snapshots before applying edits. The schematic provider now prepares clipboards for
  region-owned edits instead of returning transient undo handles.
- Repository scaffolding: the Gradle modules `manna-api`, `manna-engine`, `manna-discord`, `manna-core`,
  `manna-plugin`, `manna-testkit`, `manna-architecture-tests` and `manna-benchmarks`, and build-logic with
  the `manna.kotlin`, `manna.test` and `manna.coverage` convention plugins, detekt and ktlint.
- Supported servers: Paper 1.21.4+ and 26.x. The plugin is compiled against Paper 1.21.4 to Java 21
  bytecode; a CI job also compiles it against the latest Paper 26.x on Java 25.
- Dependencies: Kotlin 2.5.0, Quill 0.3.0 from JitPack and cloud for commands.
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
  clock and randomness only through their abstractions, scheduling only through the single
  `MannaScheduler` adapter, HTTP only in the discord module, KDoc on the public API, no mutable global
  state and no `runtime` imports from `domain` code.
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
- `manna-engine`: the content pipeline of P0-05. The categories of `drops`, `loot`, `reveals`, `schedules`,
  `locations`, `notify`, `flares`, `lang` and `config.yml` are registered in Quill with the schemas of DSL
  sections 2-8 and 17, including named and recursive section references and defaults of absent sections.
  `config.yml` substitutes `env:NAME` and keeps a webhook or a password masked in `toString`. The checks of
  Manna report `MN-REF-001`, `MN-REF-002`, `MN-SCH-001`, `MN-SCH-002`, `MN-LOOT-001`, `MN-LOOT-004`,
  `MN-CAR-001`, `MN-DSC-001` and `MN-LOC-002` with the position of the key into the same diagnostic sink as
  Quill, so an error keeps the old snapshot. The compiled `MannaSnapshot` holds the domain objects of a drop,
  its loot table, reveal plan, point provider, schedule, notification and flare. Golden files cover the
  normalized JSON of `docs/examples` and the JSON Schema of every category.
- `manna-engine`: the phase machine of P0-06. `DropMachine.step` takes every input of ARCHITECTURE section 4 and
  returns the next immutable state, the intents and the next deadline; it settles deadlines, skips a disabled phase
  without firing its events, ends with the reasons of R-DROP-10 and journals every transition (R-DROP-11). Opening
  tracks `hold` and `clicks` progress (R-OPEN-01…05), and revealing follows a supplied plan. `MannaActions` names
  the `on:` events, mechanics and targeters of DSL sections 11, 13 and 14, compiles a drop's `on:` block into a
  Quill `HandlerSet`, and selects handlers by the arguments they were written with. `MannaContentCompiler` reports
  handler diagnostics and exposes the compiled handlers of every drop.
- `manna-testkit`: `SimDrops` drives `DropMachine` on a `VirtualClock`, runs delayed actions through Quill's
  `FakeActionHost`, records the journal of phases, events and intents, and writes it for tests and reports.
- `manna-plugin`: the `validateContent` task compiles the bundled content and `docs/examples` and fails on any
  diagnostic; `check` runs it.
- Architecture rules 9 and 10: every mechanic, event, targeter and expression function registered in code is
  described in `docs/DSL.md`, and the `MN-…` codes of code and of DSL section 18 are the same set.
- `manna-testkit`: `MannaFixtures.at(root)` reads the examples of another checkout through Quill's
  `FixtureLoader.at`.
- The core runtime: `PaperDropScheduler`, a heartbeat that each tick wakes only the drops whose deadline has come
  and spreads the periodic checks over `checks.period` by the hash of the drop id, and `TickBudget`, which times
  the work of each tick, moves optional work past `perf.soft-limit` to the next tick, warns `MN-PERF-001` at most
  once a minute and reports max, p99, p95 and mean of the last minute.
- `FactsCollector` takes an immutable snapshot of the server for the conditions of schedules and spawns: players
  and their positions and permissions, the minute averages of TPS and MSPT, time of day, weather and moon phase of
  each world, and the announced restart. The server clock uses `timezone` and the root random stream gets a fresh
  seed each start.
- Storage: the Exposed DSL over HikariCP on SQLite (WAL, one writer), MariaDB or PostgreSQL by `storage.type`, with
  every table of the schema behind `storage.table_prefix` and numbered migrations in `schema_version`. A database the
  plugin cannot migrate is reported as `MN-STO-001` and disables the plugin.
- `DropManager` creates drops under `limits.max_active` (`MN-PERF-002`), the type limit and the type cooldown, steps
  their phase machines on the deadline wheel and writes them on their own storage thread: at once on a change of
  phase, in a batch every `storage.flush` otherwise. Transitions go to `audit`.
- On start the active drops come back with the time the server was off left out of their timers: `falling` lands at
  once, `opening` returns to `landed` with the hold reset, `revealing` keeps its revealed items. A drop with
  `persist: false` ends with `server_stop` and is never written.
- Enabled schedules run on the server; their next moment, last moment, pause and retries are stored and caught up
  after a restart. A schedule with conditions does not fire yet: conditions are evaluated on the server later.
- Carriers on display entities: a `sky_fall` crate falls from `from_height` (kept two blocks under the top of the
  world) at `speed`, slowed over the last `brake.distance` blocks, moved by an interpolated teleport every
  `update_every`; `appear` stands on the ground at once. The crate is a block or item display, with an item display
  parachute while it falls, a glowing beam and a text hologram in the phases of their `while`, a particle trail and an
  `Interaction` after the landing. Every entity is marked `manna:drop`, not saved with the chunk and cannot be hurt; a
  marked entity without an active drop is removed when its chunk loads. The chunk of a drop stays loaded from the fall
  to the cleanup.
- The loot of a drop is rolled from its seed when it lands, so `land` sees `loot_total`, and its reveal plan is built
  from the same seed. Every rolled entry is stored: not yet revealed, in its slot, or taken with the player and the
  time; a restart neither rerolls the loot nor puts a taken item back.
- The `virtual` container: a shared inventory per drop with its own holder and no block. Every click in it is
  cancelled; a take with a click of `take_clicks` that passes `take_limit` (refusals fire `deny` with their reason and
  play a sound) is moved to the player by the server, what does not fit drops at their feet as theirs for five seconds.
  Drags, double clicks, drops, placing and moving items in are refused. Items carry `manna:origin` until taken; one
  seen outside its container is removed and journaled as `dupe_suspect`. Rewards are icons that never reach the
  inventory, and placeholders fill the empty slots of the plan.
- Despawn: every `checks.period` a drop learns the players near it and its `despawn` rules are checked in order
  (`idle` within `idle_radius`, `empty_for`, `max_age`; `when` waits for the server conditions); before the landing
  only `when` and `max_age` count. With `on_chunk_unload: despawn` the chunk is not held and its unload ends the drop.
- `leftover`: what nobody took is discarded, thrown on the ground at the crate without the Manna mark, or carried to
  the next drop of the type, once and across restarts. The day's spawned, looted, expired and taken counts of each
  type go to `stats_daily`.
- Opening: a right click on the crate opens it (`none`), counts a click (`clicks`, faster than `min_interval` does
  not count) or starts a hold (`hold`). A hold grows every tick while the player stays within `radius`, looks at the
  crate within `look_angle` and sneaks, as `require` asks; damage, leaving, looking away and standing up break it per
  `break_on`, with `reset` or a pause. With `contest: ignore` several players hold on their own and the first opens;
  each sees their progress in a boss bar.
- Conditions run on the server: the conditions and formula weights of schedules, the conditions of types on the
  chosen point, `despawn.when` and the `when` of loot pools and entries, on the vocabulary of DSL section 10 for the
  schedule, spawn and drop contexts. A formula weight now weighs its value. A name of another context in a type
  condition, a `despawn.when` or a loot `when` is `MN-COND-001`.
- Point providers: `random_area`, `pool`, `near_player` and `caller` choose the point of a drop on the world of Paper
  (chunks load with `getChunkAtAsync`, the surface by `MOTION_BLOCKING_NO_LEAVES`), keep `separation` from the active
  drops and log `MN-LOC-001` with the counted reasons when there is no point. The points of the pools are stored in
  the `points` table and read at start.
- `on:` handlers run in game: every event of a drop runs its handlers whose arguments match, with the targeters
  `@here`, `@caller`, `@opener`, `@taker`, `@player`, `@viewers`, `@players{r}`, `@world` and `@all`, and the mechanics
  `message`, `broadcast`, `actionbar`, `title`, `bossbar`, `bossbar_remove`, `sound`, `particles`, `firework`,
  `lightning`, `explosion`, `effect`, `command` and `end`; delays wait on the server. Texts are keys of `lang/` in the
  player's language or the server's, or MiniMessage; a missing key warns once (`MN-NTF-001`). `{area}` tells the side
  and the distance of a square around the point, stable for the drop. Boss bars of `notify` templates follow their
  `audience` and refresh every second. Players with notifications off get no broadcasts.
- `/manna` commands on Brigadier with suggestions of types, drops, schedules, pools and tables: `start` (`here`,
  `at x y z [world]`, `near <player>`, `--now`, `--force`; `max_active` always holds), `stop <id|all> [--keep-loot]`,
  `list`, `info`, `tp`, `schedule list|pause|resume|skip|next`, `points add|remove|list|show`, `loot roll`,
  `validate`, `reload` (content with errors keeps the running one), `restart-at`, `log`, `debug <id>`, `debug perf`,
  `next` and `notify on|off`. Permissions are declared in `paper-plugin.yml`: `manna.admin.*` for operators,
  `manna.player` and `manna.flare.*` for everybody.
- Bundled content: the `sky_crate` template, the `common`, `rare`, `legendary` and `storm` types, their loot tables,
  the `steady` and `tense` reveal plans, the `evening` schedule (off until enabled), the `wilds` points, the countdown
  boss bar, `lang/en.yml` and a commented `config.yml`. The first start copies them into `plugins/Manna/`; files
  that already exist are never overwritten. A data folder that already has a `config.yml` is left as it is.
- `./gradlew :manna-plugin:loadTest`: 100 drops of the `content-loadtest` profile on a real Paper for three
  minutes after a warm-up; the report goes to `build/reports/loadtest/report.md`, and a tick of Manna over 30 ms
  fails the task. JMH benchmarks of the machine, loot, reveal plans, schedule conditions and point checks, with the
  baseline in `manna-benchmarks/BASELINE.md`. A nightly workflow runs both.
- A reload keeps the drops that are alive on the type and the handlers they were born with, even a type the new
  content no longer has; new drops use the new content. The README describes the installation, a quick start and
  the commands.

### Changed

- Quill is taken from JitPack as `com.github.MrRoxandi.Quill` 0.3.0 instead of Maven Central. The new `millis`
  value type replaces the private millisecond type of Manna; the diagnostics of Manna implement Quill's `Code`;
  the consumer checks run inside `ContentCompiler`; and the schemas use `define`/`ref`, `exactlyOne`-free
  one-source checking and the defaults of absent sections.
- MockBukkit is pinned to 4.40.0, the build compiled against Paper API 1.21.4. Newer builds refuse to start
  against the compile target and need a newer Paper API on the test classpath.
- Discord webhooks: the `discord{embed=<template>[, edit=true]}` mechanic renders a `discord_embed` template and sends it,
  the next call with `edit=true` changes the live message of the drop. Requests go through one queue for each webhook
  on a separate thread: edits of one message merge into the last, the rate limit of Discord (headers and 429) and
  `discord.rate_limit` are kept, a broken connection or a 5xx is retried three times (2 s, 4 s, 8 s), a 4xx is dropped
  with `MN-DSC-002`. Webhook addresses are masked in every log line, texts are cut to the limits of Discord
  (`MN-DSC-003`), `allowed_mentions` pings only the roles of `mention.roles` and never `@everyone`. The live message id
  and the payload that waited at the stop are stored in `discord_messages`; after a restart the payload is sent again if
  it is younger than `discord.stale_after`. New substitutions: `{discord.map_url}`, `{phase.text}`, `{takers.top3}`.
- Audit and anomalies: refusals of a take are written to the audit with their reason, the detector of `anomaly.*` reads
  the takes and refusals of every live drop and writes each new flag (`fast_reaction`, `rate_limited`, `steady_rhythm`)
  once for a player and a drop, firing the `anomaly{flag}` event; nobody is punished. Lines older than
  `storage.audit_days` are deleted every hour. `/manna log player <name> [days]` shows the takes and flags of a player
  (7 days by default).
- Discord summaries and staff notices: a `discord_summary` template with a `cron` and a `period` (`day` or `week`) is
  sent at each moment of the cron with the counts of the drops by type, how they ended, the five players who took the
  most and the items that were found once (`{stats.spawned}`, `{stats.looted}`, `{stats.expired}`, `{stats.items}`,
  `{stats.reasons}`, `{stats.by_type}`, `{stats.top_takers}`, `{stats.rare_items}`). When `defaults.anomaly_notify` names
  a `discord_embed` template, every anomaly flag sends it with `{player}`, `{flag}` and `{details}`.
- Placeholder bridges (optional, started when their plugin is enabled): PlaceholderAPI answers `%manna_next_in%`,
  `%manna_next_type%`, `%manna_active_count%`, `%manna_active_<n>_<field>%`, `%manna_nearest_distance%`,
  `%manna_nearest_direction%` and `%manna_player_looted_today%`; MiniPlaceholders answers the same as `<manna_…>`. The
  condition words `papi('%…%')` and `placeholder('<…>')` are evaluated by the plugin; without it the condition is false
  and `MN-BRG-001` is logged once. The API gains `MannaService.placeholders` and `registerPlaceholderQuery`.
- WorldGuard bridge (optional, started when WorldGuard is enabled): the flags `manna-spawn` and `manna-open` (allowed
  unless set to deny) refuse a point or an opening, `region_flag(flag)` and `in_region(id)` read the regions at the
  point in spawn and drop conditions, and the `wg_region{radius, height, flags}` mechanic makes a temporary region
  around the crate that is removed when the drop ends and cleaned up at the next start. Without the bridge the
  mechanic warns once as `MN-BRG-001`. The API gains `MannaService.registerProtectionProvider` and
  `registerRegionService`.
- Flares (`flares/*.yml`): an item that carries `manna:flare` and makes a drop of its type at the caller on a right
  click. The checks run in order (permission `manna.flare.<id>`, cooldown kept in the player's data, worlds,
  conditions at the player, the point by the provider from the player's position, limits of the type); a refusal
  tells its reason and keeps the item, and the item is spent only after the drop was made. `flare_used` runs the
  handlers of the flare on the new drop, a denial sends `manna.flare_denied`. `/manna flare give <player> <flare>
  [amount]` hands flares out.
- Compass and navigation: the `give_compass{target=this|nearest}` mechanic hands out a compass marked `manna:tracker`
  that points at its drop or at the nearest one, with the target set every 2 seconds. When its drop has ended,
  `compass.on_end` makes it follow the next drop (`next`, the default) or takes it away (`remove`). Players with a
  compass in a hand, or within `nav.radius` blocks of a drop, see an arrow and the distance in the action bar. New
  config keys: `compass.on_end` and `nav.radius` (0 is off).
- `/manna loot from-chest <table> [pool]` writes the items of the chest or barrel in view as a pool of `bytes` entries,
  with all their components, into `loot/<table>.yml`: a new file is created, an existing one only gains lines, so its
  comments stay. `/manna loot roll <table> [N]` now rolls 1000 times by default and reports the average count, how
  often each entry fell and the spread of rarities. A `bytes` entry that is not an item is logged as `MN-LOOT-002`.
- CraftEngine bridge (optional): items `craftengine:ns:id` work in loot, reward icons, flares and crate visuals, and
  `container.type: furniture` with the new key `container.furniture` puts a piece of CraftEngine furniture at a landed
  drop, opened by clicking it and removed with the drop. An unknown item id is logged once as `MN-LOOT-003`. The API
  gains `ContainerProvider.place(location, furniture, rows, title)` and `onClick`.
- BetterModel bridge (optional): `visual.type: model` draws the crate as a model that rides the fall, plays `fall`,
  `land`, `idle`, `open` and `empty`, and goes away with the drop. A missing model shows the `fallback` block and a
  missing animation is warned once. Built against BetterModel 2.2 (the last line for Java 21). The API gains
  `MannaService.registerVisualProvider` and `VisualProvider.move`.
- Bridges that register after the first start now get the drops restored by it: stale `wg_region` regions are removed,
  furniture clicks are heard and models are drawn.
- RoseLoot bridge (optional): `table: roseloot:<id>` in a loot table rolls that table of RoseLoot, with the place of
  the drop as its origin. Built against RoseLoot 1.4.3. A table whose bridge is not there gives nothing and is warned
  once (`MN-BRG-001`). `LootProvider` gains `roll(table, location)`.
- A stack stored by `loot from-chest` (`bytes:`) is no longer split into single items, one per slot.
- Guards: `spawn_mob` spawns mobs around the crate, vanilla (`type`) or from MythicMobs (`mythic`, optional bridge,
  built against 5.9.5). With `landed.lock_until_guards_dead` the crate stays locked while a guard lives,
  `guards_alive()` counts them, and they are removed with the drop unless `landed.despawn_guards: false`. The API gains
  `MannaService.mobProviders`; `MobProvider` now spawns one mob and the core tags and counts the guards.
- RealisticSeasons bridge (optional): `season()` (`winter`, `spring`, ...) and `temperature()` (air temperature) in
  spawn and drop conditions; without the bridge such a condition is false. The API gains
  `MannaService.registerSeasonProvider`.
- A bridge that cannot start, for example against an unexpected version of its plugin, is reported (`MN-BRG-001`)
  instead of stopping Manna.
- Web maps (optional bridges for BlueMap, squaremap, Dynmap and Pl3xMap): `map_marker{icon, label, precise}` marks the
  drop, exactly or as a zone that does not give the point away, and `map_marker_remove` or the end of the drop takes it
  off. squaremap and Pl3xMap draw circles and ignore `icon`. The API gains `MannaService.registerMapMarkerProvider`;
  `MapMarkerProvider.add` takes a `radius` instead of `precise`.
- `provider: pregenerated`: a stock of `buffer` points is found ahead of time by the nested `source` provider, and each
  point is checked again as it is taken. If no valid points remain, the source searches on demand.
- `avoid`, `biomes` and `biomes_exclude` now match on a server: an id without a namespace and a `#tag` such as
  `#minecraft:is_ocean` were never matched, so drops could land on water or in an excluded biome.

- Optional Nexo and ItemsAdder bridges resolve `nexo:<id>` and `itemsadder:<namespace>:<id>` in item settings.
- Lands, Towny, GriefPrevention and HuskClaims now supply `claimed()` and `avoid_claims` at the landing height.
  Setting `avoid_claims: false` no longer bypasses WorldGuard spawn restrictions.
- `scatter` throws loot from the crate. Pickups use the same take limits as inventory clicks.
  `personal` divides whole loot entries among nearby players at opening and restores each player's share after restart.
- Clicking an already opened crate now opens its inventory for the new viewer.
- The Paper load test exercises three simulated personal inventories per drop and reports opens and takes.
- Content packs can require enabled plugins by version, refer to local content and patch other packs.
  `/manna packs` lists the loaded packs. See `examples/packs/winter` for a RealisticSeasons example.

[Unreleased]: https://github.com/MrRoxandi/Manna/compare/v0.1.0...HEAD
[0.1.0]: https://github.com/MrRoxandi/Manna/releases/tag/v0.1.0
