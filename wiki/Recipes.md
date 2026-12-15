# Recipes

Each recipe is a set of files you copy into `plugins/Manna/` over the built-in content, then run `/manna validate` and `/manna reload`. The files live in [`examples/recipes`](https://github.com/MrRoxandi/Manna/tree/main/examples/recipes) and are compiled by the tests on every build, so they stay valid.

## PvP: a contested crate

A long lock, then a hold to open that pauses while more than one player is around the crate, and a limit per player.

`drops/pvp.yml`

```yaml
config-version: 1
extends: [templates/sky_crate]
name: "<red>Contested cargo"
tier: rare
params: { lock: 90s, reveal: tense, color: "#ff4444" }
loot: rare
phases:
  opening: { mode: hold, time: 10s, contest: pause, break_on: [damage, leave] }
container:
  take_limit: { per_player: 6 }
```

## Anarchy: against loot stealers

Personal shares and strict take limits. Nobody can empty the crate by being first.

`drops/fair.yml`

```yaml
config-version: 1
extends: [templates/sky_crate]
name: "<green>Shared cargo"
tier: common
params: { lock: 30s, reveal: shares, color: "#55ff55" }
loot: common
container:
  take_limit: { per_second: 2, min_interval: 300ms, min_reaction: 200ms }
```

`reveals/shares.yml`

```yaml
config-version: 1
mode: personal
near_radius: 8
```

## PvE: a crate with guards

The crate stays locked until the guards are dead.

`drops/guarded.yml`

```yaml
config-version: 1
extends: [templates/sky_crate]
name: "<dark_green>Guarded cargo"
tier: rare
params: { lock: 0s, color: "#228b22" }
loot: rare
phases:
  landed: { lock_until_guards_dead: true, max_wait: 15m }
on:
  land+:
    - "spawn_mob{type=minecraft:pillager, count=4, radius=6} @here"
```

## An event every Saturday

One legendary drop each Saturday at 20:00, started if at least ten players are online.

`schedules/saturday.yml`

```yaml
config-version: 1
cron: "0 20 * * SAT"     # Saturday, 20:00 in the timezone of config.yml
pick:
  legendary: 1
conditions:
  - "online >= 10"
on_fail: wait_until_true(30m)
priority: 10
```
