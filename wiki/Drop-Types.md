# Drop types

A drop type is a file in `drops/`. Its id is the path without `.yml`: `drops/templates/sky_crate.yml` is
`templates/sky_crate`. The complete list of keys is generated: [[Reference-Keys]] (section `drops`).

```yaml
config-version: 1
extends: [templates/sky_crate]
name: "<gold>Legendary cargo"
tier: legendary
icon_url: "https://example.com/icons/legendary.png"
params: { lock: 90s, reveal: tense, color: "#ff9f1a" }
loot: legendary
conditions:
  - "online >= 15"
  - "tps >= 18"
  - "since_last('legendary') > 3h"
  - "!restart_soon(20m)"
limits:
  max_active: 1
container:
  take_limit: { per_player: 4 }
phases:
  opening: { time: 12s, contest: pause }
leftover: carry_over
on:
  land+:
    - 'command{cmd="say Legendary cargo has landed: {area}"}'
```

## Top-level keys

| Key | Default | Meaning |
| --- | --- | --- |
| `name` | | the display name, MiniMessage allowed |
| `tier` | `common` | a label for conditions, colors and notifications; it does not change the logic |
| `color` | | a color for bars and Discord |
| `icon_url` | | a thumbnail for Discord |
| `persist` | `true` | `false` makes drops of this type end with `server_stop` when the server stops |
| `loot` | required | a loot table id or a table written in place; see [[Loot Tables|Loot-Tables]] |
| `reveal` | `steady` plan | a reveal plan id or a plan in place; see [[Reveal Plans|Reveal-Plans]] |
| `locations` | required | a location provider id or one in place; see [[Locations]] |
| `conditions` | `[]` | spawn conditions; all must be true |
| `limits.cooldown` | `0s` | the minimum time after a drop of this type ended |
| `limits.max_active` | no limit | active drops of this type |
| `announce` | see below | the announcement |
| `carrier`, `container` | | see [[Carrier and Container|Carrier-and-Container]] |
| `phases` | | durations and modes of the phases |
| `despawn` | `[]` | despawn rules |
| `leftover` | `discard` | what happens to loot that was not taken |
| `on` | | handlers; see [[Events and Actions|Events-and-Actions]] |

Everything with a reference accepts an id (`loot: legendary`) or an object written in place
(`loot: { rolls: 3, pools: [...] }`). An unknown id is `MN-REF-001`.

## Templates and parameters

A file with `abstract: true` is a template: it is never a drop type itself. A type lists templates in `extends` and
fills the gaps with `params`, which templates read as `${name}`:

```yaml
# drops/templates/sky_crate.yml
abstract: true
params: { lock: 60s, fall_from: 120, color: "#c8a24a" }
color: ${color}
carrier: { from_height: ${fall_from} }
phases:
  landed: { lock: "${lock}" }
```

A key in the child replaces the key of the template. A value such as `*1.5`, `+5` or `-5` changes the inherited number
instead of replacing it, and `~` deletes an inherited key. A key ending with `+` (like `land+:` above) adds its
actions to the inherited list instead of replacing it.

## Announcement

| Key | Default | Meaning |
| --- | --- | --- |
| `announce.enabled` | `true` | `false` skips the `announced` phase |
| `announce.precise` | `false` | `true` tells the exact point; `false` tells the center of a square and a compass side |
| `announce.area` | `300` | the size of that square in blocks |
| `announce.duration` | `2m` | the same as `phases.announced.duration` |

`{area}` in a text becomes something like `north-east, ~1200`: the side from the world spawn and a distance rounded to
a hundred blocks. The center is shifted randomly by the seed of the drop, so players cannot compute the point.

## Phases

| Phase | Keys | Defaults |
| --- | --- | --- |
| `announced` | `duration` | `2m` |
| `landed` | `lock`, `max_wait`, `lock_until_guards_dead`, `despawn_guards` | `0s`, `10m`, `false`, `true` |
| `opening` | `mode` (`none`, `hold`, `clicks`) and the keys of the mode | `none` |
| `open` | `timeout` | `5m` |

The `falling` phase has no keys: its length follows from the carrier (`from_height` divided by `speed`).

### Opening modes

- `none`: the first click after the lock opens the container for that player.
- `hold`: a click starts a hold. Progress grows while the player stands within `radius` (4) and looks at the crate
  (within `look_angle`, 35 degrees) if `require` contains `look`, and while sneaking if it contains `sneak`.
  The hold breaks on the events in `break_on` (`damage`, `leave`, `look_away`, `stand_up`). With `reset: true`
  (the default) progress goes back to zero, otherwise it pauses. With `contest: ignore` several players hold
  independently and the first one to finish wins; with `contest: pause` the progress of everybody stands still while
  more than one player is in the radius. The progress is shown in the boss bar of the player.
- `clicks`: `count` clicks (10), at least `min_interval` apart (250 ms); faster clicks do not count.

The player who finished is `opener` in the events from `opened` on. Anybody can take the loot, unless the reveal plan
is `personal`.

### Locking guards

`lock_until_guards_dead: true` keeps the crate locked while the mobs started by `spawn_mob` are alive (needs
MythicMobs for `mythic=`). `despawn_guards: true` removes the survivors when the drop ends.

## Despawn

A list of rules checked every `checks.period` from `landed` on. The first true rule ends the drop with the reason
`despawn:<reason>`.

```yaml
despawn:
  - idle: 15m            # nobody came within idle_radius (32) for 15 minutes
  - empty_for: 20s       # the container is empty and everything is taken
  - max_age: 2h          # counted from the moment the drop was created
  - when: "online < 2"
    reason: server_empty
  - on_chunk_unload: keep
```

`on_chunk_unload: keep` (the default) holds the chunk of the drop loaded with a plugin ticket until the drop ends.
`despawn` lets the chunk go and ends the drop when it unloads.

Before `landed`, only `when` and `max_age` can end a drop.

## Leftover

What happens to loot that was not taken when the drop ends:

- `discard`: it is gone.
- `drop_ground`: items drop next to the crate.
- `carry_over`: the items are added to the queue of the next drop of the same type. They are kept in the database and
  lost if you delete the type. `/manna stop --keep-loot` applies `carry_over` instead of the rule of the type.

## Limits

`limits.max_active` and `limits.cooldown` apply to this type. The global cap is `limits.max_active` in `config.yml`.
