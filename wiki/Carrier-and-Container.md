# Carrier and container

The **carrier** is how a drop reaches the ground and what it looks like on the way. The **container** is where the
loot lies. Both are sections of a [[drop type|Drop-Types]]; the generated key list is in [[Reference-Keys]].

## Carrier

```yaml
carrier:
  type: sky_fall
  from_height: 120
  speed: 6/s
  update_every: 4t
  brake: { distance: 6, factor: 0.3 }
  visual: { type: block_display, block: minecraft:barrel, scale: 1.2 }
  parachute: { type: item_display, item: minecraft:white_banner, offset_y: 1.6, scale: 2.0 }
  trail: { particle: campfire_signal_smoke, every: 4t, count: 2, view_distance: 160 }
  beam: { block: minecraft:light_blue_stained_glass, height: 64, glow: true, while: [falling, landed] }
  hologram: { text: "{drop.name}<reset><newline>{phase.hint}", offset_y: 0.65, while: [landed, open] }
```

| Key | Default | Meaning |
| --- | --- | --- |
| `type` | `sky_fall` | `sky_fall`, `appear`, or the id of a carrier added by an addon |
| `from_height` | `120` | blocks above the landing point where the fall starts (never above the world border minus 2) |
| `speed` | `6/s` | blocks per second |
| `update_every` | `4t` | how often the position is updated; the display interpolates between updates |
| `brake` | `{distance: 0, factor: 0.3}` | the last `distance` blocks are fallen at speed times `factor` |
| `visual` | `block_display` barrel | the look of the crate, see below |
| `parachute` | `none` | an item display above the crate |
| `trail` | `none` | particles behind the falling crate, visible within `view_distance` (128 by default) |
| `beam` | `none` | a tall glass column; `while` lists the phases it is visible in |
| `hologram` | `none` | a text above the crate; it updates once a second or on a phase change |

`appear` puts the crate on the ground at once, with no fall. Add effects with `on: land`.

An addon carrier decides the height itself, so `brake` does not apply to it (see [[Addon Development|Addon-Development]]).

### Visuals

| `visual.type` | Keys | Notes |
| --- | --- | --- |
| `block_display` | `block`, `scale` | the default; a barrel |
| `item_display` | `item`, `scale` | any item, including items of CraftEngine, ItemsAdder or Nexo |
| `model` | `model`, `scale`, `fallback` | a BetterModel model with the animations `fall`, `land`, `idle`, `open` and `empty` |

Without BetterModel, `model` reports `MN-BRG-001` and the `fallback` is used (`minecraft:barrel` by default).

Every drop uses at most six entities: the crate, the parachute, the beam, the hologram, an `Interaction` that receives
clicks, and one spare for a bridge. They carry a persistent-data tag of Manna and are never saved with the chunk; a
stray one that is left over after a crash is removed when its chunk loads. Damage and pushing are cancelled.

The hologram shows its status in the server language. Use `{phase.hint}` for a status with the relevant timer or
interaction hint, or keep `{phase.label}` and `{phase.left}` for a literal phase name and timer.

## Container

```yaml
container:
  type: virtual
  rows: 3
  title: "{drop.name}"
  take_clicks: [left, right]
  take_limit: { per_second: 3, min_interval: 150ms, per_player: 6, min_reaction: 120ms }
```

| Key | Default | Meaning |
| --- | --- | --- |
| `type` | `virtual` | `virtual`, or `furniture` with CraftEngine |
| `furniture` | | the furniture id for `type: furniture`, like `craftengine:ns:crate` |
| `rows` | `3` | 1 to 6 |
| `title` | `{drop.name}` | the window title |
| `take_clicks` | `[left, right]` | the clicks that take an item; `shift`, `number_keys` and `swap_offhand` can be added |
| `take_limit.per_second` | `3` | a token bucket per player |
| `take_limit.min_interval` | `150ms` | the shortest time between two takes of one player |
| `take_limit.per_player` | no limit | the most items one player may take from one drop |
| `take_limit.min_reaction` | `120ms` | the shortest time between an item appearing and being taken |

A `virtual` container is an inventory without a block. Hoppers, minecarts, pistons, explosions and block breaking
cannot touch it. See [[Anti-Stealing and Audit|Anti-Stealing-and-Audit]] for what the server does with each click.
