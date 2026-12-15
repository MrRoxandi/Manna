# Actions and expressions

Generated from the plugin. Do not edit by hand: run
`./gradlew :manna-engine:test -Pgolden.update=true`. Addons may add more words.

## Mechanics

| Mechanic | Arguments |
| --- | --- |
| `message` | `msg` (string) |
| `broadcast` | `msg` (string) |
| `title` | `title` (string), `subtitle` (string), `fade_in` (duration), `stay` (duration), `fade_out` (duration) |
| `actionbar` | `msg` (string) |
| `bossbar` | `template` (string) |
| `bossbar_remove` | `template` (string) |
| `sound` | `s` (string), `volume` (decimal), `pitch` (decimal) |
| `particles` | `p` (string), `count` (integer), `spread` (decimal), `speed` (decimal) |
| `firework` | `color` (string), `power` (integer), `shape` (string) |
| `lightning` | `damage` (boolean) |
| `explosion` | `power` (decimal), `damage` (boolean), `break` (boolean), `fire` (boolean) |
| `effect` | `type` (string), `duration` (duration), `amplifier` (integer) |
| `command` | `cmd` (string), `as` (string) |
| `lock` | `for` (duration) |
| `unlock` |  |
| `reveal_now` | `count` (integer) |
| `add_loot` | `loot` (string), `item` (string), `amount` (integer) |
| `extend` | `phase` (string), `by` (duration) |
| `end` | `reason` (string) |
| `set` | `var` (string), `value` (string) |
| `discord` | `embed` (string), `edit` (boolean), `webhook` (string) |
| `give_compass` | `target` (string) |
| `spawn_mob` | `type` (string), `mythic` (string), `count` (integer), `radius` (integer) |
| `map_marker` | `icon` (string), `label` (string), `precise` (boolean) |
| `map_marker_remove` | `icon` (string), `label` (string) |
| `wg_region` | `radius` (integer), `height` (integer), `flags` (string) |
| `paste_schematic` | `file` (string), `undo` (boolean), `offset` (string) |
| `money` | `amount` (decimal) |

## Targeters

| Targeter | Arguments |
| --- | --- |
| `@here` |  |
| `@caller` |  |
| `@opener` |  |
| `@taker` |  |
| `@player` |  |
| `@viewers` |  |
| `@players` | `r` (integer) |
| `@world` |  |
| `@all` |  |

## Events

| Event | Arguments | Variables |
| --- | --- | --- |
| `schedule` |  | `caller` |
| `announce` |  | `area` |
| `countdown` | `at` (duration) | `left` |
| `fall_start` |  | `fall_time` |
| `land` |  | `loot_total`, `area` |
| `unlock` |  |  |
| `open_start` |  | `player` |
| `open_progress` | `pct` (integer) | `player`, `progress` |
| `open_break` |  | `player`, `reason` |
| `opened` |  | `opener` |
| `reveal` |  | `item`, `slot` |
| `reveal_rare` |  | `item`, `slot` |
| `take` |  | `taker`, `item`, `reaction` |
| `deny` |  | `player`, `reason` |
| `looted` |  | `takers` |
| `despawn` |  | `reason` |
| `end` |  | `reason` |
| `player_enter` | `r` (integer) | `player` |
| `player_leave` | `r` (integer) | `player` |
| `player_death_near` | `r` (integer) | `player`, `killer` |
| `anomaly` |  | `player`, `flag`, `details` |
| `flare_used` |  | `player` |
| `flare_denied` |  | `player`, `reason` |

## Functions

| Function | Available in |
| --- | --- |
| `active(text): number` | schedule, spawn, drop, action line |
| `claimed(): bool` | spawn, drop, action line |
| `day_in(text): bool` | schedule, spawn, drop, action line |
| `game_time(text): text` | schedule |
| `guards_alive(): number` | drop, action line |
| `in_region(text): bool` | spawn, drop, action line |
| `looted_today(text): number` | schedule, spawn, drop, action line |
| `moon_phase(text): text` | schedule |
| `papi(text): text` | schedule, spawn, drop, action line |
| `permission_count(text): number` | schedule, spawn, drop, action line |
| `placeholder(text): text` | schedule, spawn, drop, action line |
| `players_in_world(text): number` | schedule, spawn, drop, action line |
| `players_near(number): number` | spawn, drop, action line |
| `region_flag(text): bool` | spawn, drop, action line |
| `restart_soon(number): bool` | schedule, spawn, drop, action line |
| `season(): text` | spawn, drop, action line |
| `since_last(text): number` | schedule, spawn, drop, action line |
| `temperature(): number` | spawn, drop, action line |
| `time_in(text): bool` | schedule, spawn, drop, action line |
| `weather(text): text` | schedule |

## Variables

| Variable | Available in |
| --- | --- |
| `active_total` | schedule, spawn, drop, action line |
| `announce.{precise}` | drop, action line |
| `biome` | spawn, drop, action line |
| `caller` | spawn, drop, action line |
| `dimension` | spawn, drop, action line |
| `distance_to_spawn` | spawn, drop, action line |
| `drop.{id, type, tier, age}` | drop, action line |
| `game_time` | spawn, drop, action line |
| `loc.{world, x, y, z}` | spawn, drop, action line |
| `loot_left` | drop, action line |
| `loot_revealed` | drop, action line |
| `loot_total` | drop, action line |
| `max_players` | schedule, spawn, drop, action line |
| `moon_phase` | spawn, drop, action line |
| `mspt` | schedule, spawn, drop, action line |
| `nearby` | drop, action line |
| `online` | schedule, spawn, drop, action line |
| `opener` | drop, action line |
| `phase` | drop, action line |
| `phase_age` | drop, action line |
| `tps` | schedule, spawn, drop, action line |
| `uptime` | schedule, spawn, drop, action line |
| `viewers` | drop, action line |
| `weather` | spawn, drop, action line |
