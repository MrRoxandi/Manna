# Conditions and expressions

A condition is an expression that must be true. Expressions are written in the Quill expression language (JEXL with a
short form), and they appear in `conditions`, in the weights of `pick`, in `despawn.when`, in `when` of loot, in `scale`
and in `?` guards of actions.

```yaml
conditions:
  - "online >= 15"
  - "tps >= 18"
  - "since_last('legendary') > 3h"
  - "!restart_soon(20m)"
  - "time_in('18:00-23:00') && day_in(['SAT', 'SUN'])"
```

A list means **and**. For other shapes use the groups `all`, `any` and `not`. Durations like `3h` are numbers of
**milliseconds** inside an expression, so `since_last('legendary') > 3h` compares milliseconds.

A formula in a weight or a value starts with `=`: `storm: "=weather('world') == 'thunder' ? 40 : 0"`.

## Three contexts

What you can use depends on where the expression sits. A function used in the wrong place is `MN-COND-001`, found when
the content loads.

| Context | Used in | Adds to the always-available words |
| --- | --- | --- |
| schedule | schedule conditions and weights | nothing |
| spawn | conditions of a type or a flare | the point (`loc`, `biome`, `dimension`, `players_near(r)` ...) |
| drop | `despawn.when`, `?` in `on:`, loot `when` | `drop`, `phase`, `viewers`, `nearby`, loot counters, `opener` |

### Always available

| Name | Meaning |
| --- | --- |
| `online`, `max_players` | players online, slots |
| `tps`, `mspt` | the one-minute averages |
| `uptime` | milliseconds since the server started |
| `active_total`, `active(type)` | active drops, in all or of a type |
| `since_last(type)` | milliseconds since the last drop of that type ended; a very large number if never |
| `looted_today(type?)` | drops looted today in the time zone of `config.yml` |
| `time_in(window)`, `day_in(list)` | the time of day and the day of the week |
| `players_in_world(world)` | |
| `permission_count(perm)` | online players that have the permission |
| `game_time(world)` | `day`, `dusk`, `night` or `dawn` |
| `weather(world)` | `clear`, `rain` or `thunder` |
| `moon_phase(world)` | `full`, `waning_gibbous` ... `new` |
| `restart_soon(d)` | true if a known restart is less than `d` away; set it with `/manna restart-at` |
| `random()`, `clamp`, `min`, `max`, `abs`, `floor`, `ceil`, `round` | |

### Spawn context

`loc.world`, `loc.x`, `loc.y`, `loc.z`, `biome` (`minecraft:plains`), `dimension` (`overworld`, `nether`, `end`),
`weather`, `game_time` and `moon_phase` for the point's world, `players_near(r)`, `distance_to_spawn`, and `caller`
(`schedule:evening`, `flare:Steve`).

### Drop context

`drop.id`, `drop.type`, `drop.tier`, `drop.age`, `phase`, `phase_age`, `viewers` (players looking into the container),
`nearby` (players within `near_radius`), `loot_total`, `loot_revealed`, `loot_left`, `opener` (a name or empty),
`announce.precise`.

### Words added by integrations

| Name | Needs |
| --- | --- |
| `season()`, `temperature()` | RealisticSeasons |
| `region_flag(flag)`, `in_region(id)` | WorldGuard |
| `claimed()` | Lands, Towny, GriefPrevention or HuskClaims; `false` without them |
| `guards_alive()` | MythicMobs |
| `papi('%...%')` | PlaceholderAPI |
| `placeholder('<...>')` | MiniPlaceholders |

Add-ons can add more; see [[Addon Development|Addon-Development]]. The generated list of everything the plugin knows is
[[Reference-Actions]].
