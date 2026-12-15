# Moving from BAirDrop or AxEnvoys

There is no converter. Rewrite the settings as Manna content; the tables show where each idea lives.
Keys are listed in [[Configuration keys|Reference-Keys]].

## AxEnvoys

| AxEnvoys | Manna |
| --- | --- |
| a file in `envoys/` | a file in `schedules/` |
| `crates` weights of an envoy | `pick` of the schedule |
| `every`, `times` | `every`, `cron` |
| `min-players` | `conditions: ["online >= 2"]` |
| `timeout-time` | a `despawn` rule with `max_age` |
| `random-spawn` | a file in `locations/` with `provider: random_area` |
| `not-on-blocks` | `avoid` of the location |
| `pre-defined-spawns` | `provider: pool` and `/manna points add` |
| a file in `crates/` | a file in `drops/` |
| `display-name` | `name` |
| `block` | `carrier.visual.block` |
| `falling-block` | `carrier` of type `sky_fall` |
| `hologram` | `carrier.hologram` |
| `required-interactions` | `phases.opening` with `mode: clicks` and `count` |
| `rewards` with `commands` | loot entries with `reward` action lists |
| `flare` | a file in `flares/` |

One AxEnvoys start spawns `amount` crates. A Manna schedule starts one drop each time it fires, so use a shorter
`every` and cap the total with `limits.active_total`.

## BAirDrop

| BAirDrop | Manna |
| --- | --- |
| a file in `airdrops/` | a file in `drops/` |
| `air-name` | `name` |
| `chest-inventory-size: 54` | `container.rows: 6` |
| `air-spawn-world`, `air-spawn-radius-min`, `air-spawn-radius-max` | `worlds`, `radius` and `min_from_spawn` of a location |
| `flatness-check` | `flat` of a location |
| `use-static-loc`, `static-location` | `provider: pool` with one point |
| `timeToStart` | `announce.duration` |
| `openingTime` | `phases.landed.lock` |
| `min-online-players` | `conditions: ["online >= 1"]` |
| `spawn-chance` | a weight in `pick` of a schedule |
| `stop-when-empty` | a `despawn` rule with `empty_for` |
| `time-stop-event` | a `despawn` rule with `max_age` |
| `air-holo` lines | `carrier.hologram.text` |
| schematics | the `schematic` mechanic with WorldEdit installed |

Check the time unit of each old value before copying it: Manna durations carry their unit, such as `30s` or `5m`.
