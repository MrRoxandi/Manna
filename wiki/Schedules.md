# Schedules

A schedule is a file in `schedules/`. It decides **when** a drop starts and **which type** it picks. The place
comes from the type's [[Locations]].

```yaml
config-version: 1
enabled: true
windows: ["18:00-23:30"]
every: 40m..70m
pick:
  common: 50
  rare: 30
  storm: "=weather('world') == 'thunder' ? 40 : 0"
  legendary: "=online > 25 ? 10 : 0"
limits:
  active_total: 3
  active_per_world: 2
  cooldown_per_type: 20m
conditions:
  - "online >= 3"
on_fail: retry(5m, 3)
catch_up: skip
```

The schedule that ships with Manna has `enabled: false`; turn it on when your loot and points are ready.

## When

Set exactly one of `every` or `cron`. Neither or both is `MN-SCH-001`.

- `every: 40m..70m` picks a fresh moment from the range after each start. A single duration (`every: 1h`) is fixed.
- `cron: "0 20 * * SAT"` is a five-field cron expression in the time zone of `config.yml`.
- `windows: ["18:00-23:30"]` restricts the time of day. A moment outside every window is skipped, and the next one
  is counted from the start of the next window (for `every`) or from the next match inside a window (for `cron`).
- `days: [SAT, SUN]` restricts the days of the week.

## Which type

`pick` maps a type id to a weight. A weight is a number or a formula starting with `=`. Formulas see the server state
(`online`, `tps`, `weather(...)`, `since_last(...)`, and so on), so you can make a rare type likelier at night
or when the server is full. A type whose own `conditions` are false is dropped from the choice. If every weight is
statically zero, `MN-SCH-002` warns.

## What happens at the moment

1. The `limits` are checked: `active_total`, `active_per_world`, `active_per_type`, `cooldown_per_type`.
2. Then the `conditions` of the schedule.
3. Then a type is chosen from `pick`.
4. Then a point is chosen by the locations of that type.

A failure at any step goes to `on_fail`:

| Value | Meaning |
| --- | --- |
| `skip` | wait for the next moment |
| `retry(5m, 3)` | try again after 5 minutes, up to 3 times (the default) |
| `wait_until_true(30m)` | check every `checks.schedule_poll` (30 seconds) for up to 30 minutes |

## Restarts

`catch_up` decides what happens when the next moment passed while the server was off: `skip` (default) counts again
from now; `run_once` starts one drop at once if the conditions are true. Paused schedules stay paused after a restart.

## Several schedules

Schedules are independent. If two fire in the same tick, the one with the higher `priority` goes first, then the
lower id.

## Commands

`/manna schedule list`, `pause <id>`, `resume <id>`, `skip <id>` and `next <id>`. `next` shows the time, the type that
would be chosen right now (a hint, not a promise) and the state of the limits. Players can use `/manna next` and the
placeholders `%manna_next_in%` and `%manna_next_type%`.
