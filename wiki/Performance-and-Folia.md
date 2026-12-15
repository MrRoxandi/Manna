# Performance and Folia

## Budget

Manna is designed for **up to 100 active drops** at once. The goal is under **30 ms per tick** of Manna's own work in the
worst tick, and a nightly test in CI checks it with 100 drops (the latest run: 19 ms at most, with a 99th percentile
of 4 to 7 ms on a build machine). Your server will differ, so measure it with `/manna debug perf`.

How it stays cheap:

- The work in a normal tick depends on how many drops have a deadline *now*, not on how many exist.
- The engine that moves drops through phases is pure Kotlin, with no Bukkit calls.
- The database and Discord work on their own threads and never block the tick.
- Chunks and terrain are checked asynchronously.

`limits.max_active` (100) is a hard cap: past it no new drop is created and `MN-PERF-002` is logged.

If one tick goes past `perf.soft-limit` (30 ms), optional work (holograms, particles, checks of players) moves to the next
tick and `MN-PERF-001` is logged. Taking items, revealing and changing phases are never postponed.

## Folia

The plugin declares `folia-supported: true`, and the code is written for Folia's regions: drops, blocks and entities are
touched only on the thread that owns them, and a player is reached through the scheduler of that player. The tests cover
the ownership rules on both platforms.

> **Status: experimental.** The Folia path has been built and tested, but it has not yet been run on a live Folia
> server with real players. Test it on a staging server first. Please report what you find.

## Versions

Paper 1.21.4 or newer, and Paper 26.x on Java 25. The build is tested against the oldest supported API and against the
latest Paper.
