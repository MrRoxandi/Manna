# Reveal plans

A reveal plan says how the loot appears in the open container. It is a file in `reveals/` or an object written in
place. Without one, the built-in `steady` is used.

```yaml
config-version: 1
mode: stepwise
first_delay: 3s
interval: 1s..3s
order: rarity_asc
rare_last: true
slots: random
placeholders: gray_pane
clock: while_viewed
scale: "=1 + clamp(nearby - 1, 0, 6) * 0.1"
waves:
  - count: 4
  - pause: 15s
  - count: rest
announce_rarities: [epic, legendary]
sounds:
  each: { s: block.barrel.open, volume: 0.6, pitch: 1.2 }
  rare: { s: ui.toast.challenge_complete, volume: 1.0, pitch: 1.0 }
```

## Modes

| Mode | What happens |
| --- | --- |
| `stepwise` | Items appear one after another with a delay (default). |
| `instant` | All items appear in one step. Good for PvE servers and for comparison. |
| `scatter` | Items fly out of the crate as item entities, in a random direction. The container does not open. `scatter.spread` sets the speed, 8 by default. |
| `personal` | The whole entries are split evenly among the players within `near_radius` when the crate opens. Each player sees only their own share; a seeded draw gives out the remainder. Only equal shares are supported. |

## Timing

| Key | Default | Meaning |
| --- | --- | --- |
| `interval` | `1s..2s` | the delay before each item: a number, a range, or a distribution |
| `first_delay` | the same as `interval` | the delay before the first item |
| `waves` | one wave | a list of `{count: N}` or `{count: rest}` steps and `{pause: duration}` steps |
| `clock` | `always` | `while_viewed` counts time only while somebody has the container open, `while_near` only while a player is within `near_radius` |
| `near_radius` | `6` | blocks |
| `scale` | `1` | a formula for the speed multiplier, evaluated before each delay with `viewers` and `nearby` available. The delay is `interval / scale`, and `scale` is clamped to `0.25..4` |

On a paused clock, elapsed time is neither lost nor accumulated.

## Order and slots

| Key | Values | Meaning |
| --- | --- | --- |
| `order` | `random` (default), `rarity_asc`, `rarity_desc`, `as_rolled` | the order the items come in |
| `rare_last` | `true` or `false` | move the entries of `rare` and above to the end, keeping their own order |
| `slots` | `random` (default), `sequential`, `spread` | where an item lands; `spread` goes as far from taken slots as it can |
| `placeholders` | `none`, `gray_pane`, or an item id | fillers in the empty slots. They cannot be taken and are replaced by an item |

If no slot is free, the reveal waits until one is. That wait does not count as a pause of the wave.

## Announcements and sounds

`announce_rarities` (default `rare`, `epic`, `legendary`) are the rarities that fire `reveal_rare`. `sounds.each`
plays on every item, `sounds.rare` on those. Every item fires the event `reveal`; see
[[Events and Actions|Events-and-Actions]].

A table with more entries than the container has slots reports `MN-REV-001`: the reveal will wait for free slots.
