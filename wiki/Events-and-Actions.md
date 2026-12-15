# Events and actions

The `on:` section of a drop, flare or schedule maps an **event** to a list of **actions**.

```yaml
on:
  announce:
    - "broadcast{msg=manna.announce}"
    - "discord{embed=drop_live}"
  countdown{at=30s}:
    - "bossbar{template=countdown_bar}"
  land:
    - "sound{s=entity.lightning_bolt.thunder, volume=2} @here"
    - "particles{p=explosion, count=30} @here"
  open_progress{pct=50}:
    - "message{msg='<gray>Halfway'} @opener"
  reveal_rare:
    - "firework{color='#ffaa00'} @here"
  end:
    - "bossbar_remove{template=countdown_bar}"
```

An action line has the shape `mechanic{arg=value, ...} @targeter`. Put a line that contains a colon and a space in
single quotes. A trailing `+` on an event key (`land+:`) adds to the actions inherited from a template instead of
replacing them. Flow actions: `delay{t}`, `sequence`, `random`, `chance`, `repeat` and `if`. A `?` condition guards one
action, using the [[drop context|Conditions-and-Expressions]].

## Events

| Event | When | Extra variables |
| --- | --- | --- |
| `schedule` | the drop is created | `caller` |
| `announce` | `announced` starts | `area` |
| `countdown{at}` | `at` before the end of `announced` | `left` |
| `fall_start` | `falling` starts | `fall_time` |
| `land` | the crate lands and the loot is rolled | `loot_total` |
| `unlock` | the lock ends | |
| `open_start` | a player starts opening | `player` |
| `open_progress{pct}` | progress crosses `pct` (25, 50, 75) | `player`, `progress` |
| `open_break` | a hold is broken | `player`, `reason` |
| `opened` | the opening is finished | `opener` |
| `reveal` | an item appears | `item.name`, `item.amount`, `item.rarity`, `slot` |
| `reveal_rare` | a rare item appears | as `reveal` |
| `take` | an item is taken | `taker`, `item.*`, `reaction` |
| `deny` | a take is refused | `player`, `reason` (`rate`, `interval`, `reaction`, `per_player`) |
| `looted` | everything is taken | `takers.top3` |
| `despawn` | a despawn rule fired | `reason` |
| `end` | the drop ended for any reason | `reason` |
| `player_enter{r}`, `player_leave{r}` | a player enters or leaves the radius | `player` |
| `player_death_near{r}` | a player dies in the radius | `player`, `killer` |
| `anomaly` | an anomaly flag | `player`, `flag`, `details` |

Flares add `flare_used` and `flare_denied`.

## Substitutions

Texts and arguments may contain `{...}`: `{drop.id}`, `{drop.name}`, `{drop.type}`, `{drop.tier}`, `{drop.color}`,
`{drop.icon_url}`, `{x}`, `{y}`, `{z}`, `{world}`, `{area}`, `{phase}`, `{phase.label}`, `{phase.left}` (as `mm:ss`),
`{phase.text}`, `{caller}`, `{opener}`, `{player}`, `{taker}`, `{item.name}`, `{item.amount}`, `{item.rarity}`,
`{reason}`, `{loot.left}`, `{loot.total}`, `{takers.top3}`, `{discord.map_url}`, `{now}` and `{stats.*}` in summaries,
plus the variables of the event. An unknown one is `QL-ACT-014`.

## Targeters

| Targeter | Who |
| --- | --- |
| `@here` | the point of the drop (for sounds, particles, mobs) |
| `@caller` | whoever started it (a flare, a player command) |
| `@opener`, `@taker`, `@player` | the player from the event |
| `@viewers` | players with the container open |
| `@players{r=32}` | players within a radius of the drop |
| `@world` | players in the world of the drop |
| `@all` | everybody online, except those who turned notifications off |

## Mechanics

The complete table of mechanics, with arguments, defaults and the events and targeters that fit each, is generated from
the plugin: [[Reference-Actions]]. Some groups:

- **messages**: `message`, `broadcast`, `title`, `actionbar`, `bossbar`, `bossbar_remove`, `discord`;
- **effects**: `sound`, `particles`, `firework`, `lightning`, `explosion`, `effect`;
- **the drop**: `lock`, `unlock`, `reveal_now`, `add_loot`, `extend`, `end`, `set` (drop variables `var.<name>`);
- **the world**: `command` (as `console`, `caller`, `taker` or `player`), `spawn_mob`, `give_compass`;
- **integrations**: `map_marker`, `map_marker_remove`, `wg_region`, `paste_schematic`, `money`.
