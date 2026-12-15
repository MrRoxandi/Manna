# Configuration keys

Generated from the schemas of the plugin. Do not edit by hand: run
`./gradlew :manna-engine:test -Pgolden.update=true`.

## config

| Key | Values | Default |
| --- | --- | --- |
| `id` | Text such as "x" |  |
| `abstract` | A boolean such as true |  |
| `extends` | Text such as "x" or list |  |
| `params` | section |  |
| `config-version` | A whole number such as 3 |  |
| `language` | Text such as "x" | `en` |
| `timezone` | Text such as "x" |  |
| `storage` | section |  |
| `storage.type` | `sqlite`, `mariadb`, `postgresql` | `sqlite` |
| `storage.file` | Text such as "x" | `data.db` |
| `storage.host` | Text such as "x" |  |
| `storage.port` | A whole number such as 3 |  |
| `storage.database` | Text such as "x" |  |
| `storage.user` | Text such as "x" |  |
| `storage.password` | Text such as "x" |  |
| `storage.pool` | section |  |
| `storage.pool.size` | A whole number such as 3 | `4` |
| `storage.table_prefix` | Text such as "x" | `manna_` |
| `storage.flush` | A duration such as 30s, 20t or 1h30m | `5s` |
| `storage.audit_days` | A whole number such as 3 | `30` |
| `limits` | section |  |
| `limits.max_active` | A whole number such as 3 | `100` |
| `checks` | section |  |
| `checks.period` | A duration such as 30s, 20t or 1h30m | `20t` |
| `checks.schedule_poll` | A duration such as 30s, 20t or 1h30m | `30s` |
| `perf` | section |  |
| `perf.soft-limit` | A duration in milliseconds such as 120ms, 1.5s or 1s200ms | `30ms` |
| `anomaly` | section |  |
| `anomaly.fast_ms` | A duration in milliseconds such as 120ms, 1.5s or 1s200ms | `180ms` |
| `anomaly.fast_count` | A whole number such as 3 | `3` |
| `anomaly.denied_count` | A whole number such as 3 | `5` |
| `anomaly.rhythm_ms` | A duration in milliseconds such as 120ms, 1.5s or 1s200ms | `15ms` |
| `discord` | section |  |
| `discord.webhooks` | section |  |
| `discord.rate_limit` | An amount per a duration, such as 6/s or 4/h | `5/s` |
| `discord.stale_after` | A duration such as 30s, 20t or 1h30m | `30m` |
| `discord.map_url` | Text such as "x" |  |
| `compass` | section |  |
| `compass.on_end` | Text such as "x" | `next` |
| `nav` | section |  |
| `nav.radius` | A whole number such as 3 | `0` |
| `defaults` | section |  |
| `defaults.anomaly_notify` | Text such as "x" |  |
| `constants` | section |  |

## drops

| Key | Values | Default |
| --- | --- | --- |
| `id` | Text such as "x" |  |
| `abstract` | A boolean such as true |  |
| `extends` | Text such as "x" or list |  |
| `params` | section |  |
| `config-version` | A whole number such as 3 |  |
| `name` | Text such as "x" |  |
| `tier` | Text such as "x" | `common` |
| `color` | A color as #rrggbb, #aarrggbb or a name such as gold | `#ffffff` |
| `icon_url` | Text such as "x" |  |
| `persist` | A boolean such as true | `true` |
| `loot` | Text such as "x" or section |  |
| `loot.rolls` | A whole number such as 3 or A range of decimal values, such as 3..6 |  |
| `loot.guaranteed` | list | `[]` |
| `loot.guaranteed[].item` | An id such as minecraft:barrel or a bare plain |  |
| `loot.guaranteed[].bytes` | Text such as "x" |  |
| `loot.guaranteed[].table` | Text such as "x" |  |
| `loot.guaranteed[].loot` | Text such as "x" |  |
| `loot.guaranteed[].reward` | list |  |
| `loot.guaranteed[].amount` | A whole number such as 3 or A range of decimal values, such as 3..6 | `1` |
| `loot.guaranteed[].name` | Text such as "x" |  |
| `loot.guaranteed[].lore` | list |  |
| `loot.guaranteed[].enchant` | section |  |
| `loot.guaranteed[].icon` | An id such as minecraft:barrel or a bare plain |  |
| `loot.guaranteed[].weight` | A decimal number such as 0.5 | `1.0` |
| `loot.guaranteed[].rarity` | Text such as "x" | `common` |
| `loot.guaranteed[].unique` | A boolean such as true | `false` |
| `loot.guaranteed[].max` | A whole number such as 3 |  |
| `loot.guaranteed[].when` | Text such as "x" |  |
| `loot.pools` | list |  |
| `loot.pools[].weight` | A decimal number such as 0.5 | `1.0` |
| `loot.pools[].when` | Text such as "x" |  |
| `loot.pools[].entries` | list |  |
| `loot.pools[].entries[].item` | An id such as minecraft:barrel or a bare plain |  |
| `loot.pools[].entries[].bytes` | Text such as "x" |  |
| `loot.pools[].entries[].table` | Text such as "x" |  |
| `loot.pools[].entries[].loot` | Text such as "x" |  |
| `loot.pools[].entries[].reward` | list |  |
| `loot.pools[].entries[].amount` | A whole number such as 3 or A range of decimal values, such as 3..6 | `1` |
| `loot.pools[].entries[].name` | Text such as "x" |  |
| `loot.pools[].entries[].lore` | list |  |
| `loot.pools[].entries[].enchant` | section |  |
| `loot.pools[].entries[].icon` | An id such as minecraft:barrel or a bare plain |  |
| `loot.pools[].entries[].weight` | A decimal number such as 0.5 | `1.0` |
| `loot.pools[].entries[].rarity` | Text such as "x" | `common` |
| `loot.pools[].entries[].unique` | A boolean such as true | `false` |
| `loot.pools[].entries[].max` | A whole number such as 3 |  |
| `loot.pools[].entries[].when` | Text such as "x" |  |
| `reveal` | Text such as "x" or section |  |
| `reveal.mode` | `stepwise`, `instant`, `scatter`, `personal` | `stepwise` |
| `reveal.interval` | A duration such as 30s, 20t or 1h30m or A range of duration values, such as 0.8s..2.5s or A distribution such as normal(1.0, 0.1), uniform(2, 5) or weighted{a: 3, b: 1} | `1s..2s` |
| `reveal.first_delay` | A duration such as 30s, 20t or 1h30m or A range of duration values, such as 0.8s..2.5s or A distribution such as normal(1.0, 0.1), uniform(2, 5) or weighted{a: 3, b: 1} |  |
| `reveal.order` | `random`, `rarity_asc`, `rarity_desc`, `as_rolled` | `random` |
| `reveal.rare_last` | A boolean such as true | `false` |
| `reveal.slots` | `random`, `sequential`, `spread` | `random` |
| `reveal.placeholders` | `none`, `gray_pane` or An id such as minecraft:barrel or a bare plain | `none` |
| `reveal.waves` | list |  |
| `reveal.waves[].count` | A whole number such as 3 or `rest` |  |
| `reveal.waves[].pause` | A duration such as 30s, 20t or 1h30m |  |
| `reveal.clock` | `always`, `while_viewed`, `while_near` | `always` |
| `reveal.near_radius` | A whole number such as 3 | `6` |
| `reveal.scale` | Text such as "x" | `1` |
| `reveal.announce_rarities` | list | `[rare, epic, legendary]` |
| `reveal.sounds` | section |  |
| `reveal.sounds.each` | section |  |
| `reveal.sounds.each.s` | An id such as minecraft:barrel or a bare plain |  |
| `reveal.sounds.each.volume` | A decimal number such as 0.5 | `1.0` |
| `reveal.sounds.each.pitch` | A decimal number such as 0.5 | `1.0` |
| `reveal.sounds.rare` | section |  |
| `reveal.sounds.rare.s` | An id such as minecraft:barrel or a bare plain |  |
| `reveal.sounds.rare.volume` | A decimal number such as 0.5 | `1.0` |
| `reveal.sounds.rare.pitch` | A decimal number such as 0.5 | `1.0` |
| `reveal.scatter` | section |  |
| `reveal.scatter.spread` | A whole number such as 3 | `8` |
| `reveal.personal` | section |  |
| `reveal.personal.share` | A decimal number such as 0.5 | `1.0` |
| `locations` | Text such as "x" or section |  |
| `locations.provider` | `random_area`, `pool`, `near_player`, `caller`, `region`, `pregenerated` |  |
| `locations.worlds` | list | `[world]` |
| `locations.center` | section |  |
| `locations.center.x` | A whole number such as 3 | `0` |
| `locations.center.z` | A whole number such as 3 | `0` |
| `locations.radius` | A whole number such as 3 | `2000` |
| `locations.min` | section |  |
| `locations.min.x` | A whole number such as 3 | `0` |
| `locations.min.z` | A whole number such as 3 | `0` |
| `locations.max` | section |  |
| `locations.max.x` | A whole number such as 3 | `0` |
| `locations.max.z` | A whole number such as 3 | `0` |
| `locations.pool` | Text such as "x" |  |
| `locations.pick` | Text such as "x" | `weighted` |
| `locations.select` | `random`, `most_players_around`, `fewest_recent_drops` | `random` |
| `locations.ring` | A range of decimal values, such as 3..6 | `200..600` |
| `locations.permission` | Text such as "x" |  |
| `locations.offset` | A range of decimal values, such as 3..6 | `0..0` |
| `locations.region` | Text such as "x" |  |
| `locations.buffer` | A whole number such as 3 | `5` |
| `locations.source` | Text such as "x" or section |  |
| `locations.attempts` | A whole number such as 3 | `30` |
| `locations.min_from_spawn` | A whole number such as 3 | `0` |
| `locations.separation` | A whole number such as 3 | `200` |
| `locations.players_min` | A whole number such as 3 | `0` |
| `locations.biomes` | list |  |
| `locations.biomes_exclude` | list | `[]` |
| `locations.flat` | A whole number such as 3 | `2` |
| `locations.avoid` | list | `[water, lava, powder_snow, #minecraft:leaves]` |
| `locations.require_sky` | A boolean such as true |  |
| `locations.avoid_claims` | A boolean such as true | `true` |
| `conditions` | list | `[]` |
| `limits` | section |  |
| `limits.cooldown` | A duration such as 30s, 20t or 1h30m | `0s` |
| `limits.max_active` | A whole number such as 3 |  |
| `announce` | section |  |
| `announce.enabled` | A boolean such as true | `true` |
| `announce.precise` | A boolean such as true | `false` |
| `announce.area` | A whole number such as 3 | `300` |
| `announce.duration` | A duration such as 30s, 20t or 1h30m |  |
| `carrier` | section |  |
| `carrier.type` | `sky_fall`, `appear` | `sky_fall` |
| `carrier.from_height` | A whole number such as 3 | `120` |
| `carrier.speed` | An amount per a duration, such as 6/s or 4/h | `6/s` |
| `carrier.update_every` | A duration such as 30s, 20t or 1h30m | `4t` |
| `carrier.brake` | section |  |
| `carrier.brake.distance` | A whole number such as 3 | `0` |
| `carrier.brake.factor` | A decimal number such as 0.5 | `0.3` |
| `carrier.visual` | section |  |
| `carrier.visual.type` | `block_display`, `item_display`, `model` | `block_display` |
| `carrier.visual.block` | An id such as minecraft:barrel or a bare plain | `minecraft:barrel` |
| `carrier.visual.item` | An id such as minecraft:barrel or a bare plain |  |
| `carrier.visual.model` | Text such as "x" |  |
| `carrier.visual.scale` | A decimal number such as 0.5 | `1.0` |
| `carrier.visual.fallback` | Text such as "x" |  |
| `carrier.parachute` | `none` or section | `none` |
| `carrier.parachute.type` | `item_display` | `item_display` |
| `carrier.parachute.item` | An id such as minecraft:barrel or a bare plain |  |
| `carrier.parachute.offset_y` | A decimal number such as 0.5 | `1.0` |
| `carrier.parachute.scale` | A decimal number such as 0.5 | `1.0` |
| `carrier.trail` | `none` or section | `none` |
| `carrier.trail.particle` | An id such as minecraft:barrel or a bare plain |  |
| `carrier.trail.every` | A duration such as 30s, 20t or 1h30m | `4t` |
| `carrier.trail.count` | A whole number such as 3 | `1` |
| `carrier.trail.view_distance` | A whole number such as 3 | `64` |
| `carrier.beam` | `none` or section | `none` |
| `carrier.beam.block` | An id such as minecraft:barrel or a bare plain | `minecraft:beacon` |
| `carrier.beam.height` | A whole number such as 3 | `64` |
| `carrier.beam.glow` | A boolean such as true | `true` |
| `carrier.beam.while` | list |  |
| `carrier.hologram` | `none` or section | `none` |
| `carrier.hologram.text` | Text such as "x" |  |
| `carrier.hologram.offset_y` | A decimal number such as 0.5 | `1.0` |
| `carrier.hologram.while` | list |  |
| `container` | section |  |
| `container.type` | `virtual`, `furniture` | `virtual` |
| `container.furniture` | Text such as "x" |  |
| `container.rows` | A whole number such as 3 | `3` |
| `container.title` | Text such as "x" | `{drop.name}` |
| `container.take_clicks` | list | `[left, right]` |
| `container.take_limit` | section |  |
| `container.take_limit.per_second` | A whole number such as 3 | `3` |
| `container.take_limit.min_interval` | A duration in milliseconds such as 120ms, 1.5s or 1s200ms | `150ms` |
| `container.take_limit.per_player` | A whole number such as 3 |  |
| `container.take_limit.min_reaction` | A duration in milliseconds such as 120ms, 1.5s or 1s200ms | `120ms` |
| `phases` | section |  |
| `phases.announced` | section |  |
| `phases.announced.duration` | A duration such as 30s, 20t or 1h30m | `2m` |
| `phases.landed` | section |  |
| `phases.landed.lock` | A duration such as 30s, 20t or 1h30m | `0s` |
| `phases.landed.max_wait` | A duration such as 30s, 20t or 1h30m | `10m` |
| `phases.landed.lock_until_guards_dead` | A boolean such as true | `false` |
| `phases.landed.despawn_guards` | A boolean such as true | `true` |
| `phases.opening` | section |  |
| `phases.opening.mode` | `none`, `hold`, `clicks` | `none` |
| `phases.opening.time` | A duration such as 30s, 20t or 1h30m | `8s` |
| `phases.opening.radius` | A whole number such as 3 | `4` |
| `phases.opening.look_angle` | A decimal number such as 0.5 | `35.0` |
| `phases.opening.require` | list | `[look]` |
| `phases.opening.break_on` | list | `[damage, leave]` |
| `phases.opening.reset` | A boolean such as true | `true` |
| `phases.opening.contest` | `ignore`, `pause` | `ignore` |
| `phases.opening.count` | A whole number such as 3 | `10` |
| `phases.opening.min_interval` | A duration in milliseconds such as 120ms, 1.5s or 1s200ms | `250ms` |
| `phases.open` | section |  |
| `phases.open.timeout` | A duration such as 30s, 20t or 1h30m | `5m` |
| `despawn` | list |  |
| `despawn[].idle` | A duration such as 30s, 20t or 1h30m |  |
| `despawn[].idle_radius` | A whole number such as 3 | `32` |
| `despawn[].empty_for` | A duration such as 30s, 20t or 1h30m |  |
| `despawn[].max_age` | A duration such as 30s, 20t or 1h30m |  |
| `despawn[].when` | Text such as "x" |  |
| `despawn[].reason` | Text such as "x" |  |
| `despawn[].on_chunk_unload` | `keep`, `discard` |  |
| `leftover` | `discard`, `drop_ground`, `carry_over` | `discard` |
| `on` | section |  |

## flares

| Key | Values | Default |
| --- | --- | --- |
| `id` | Text such as "x" |  |
| `abstract` | A boolean such as true |  |
| `extends` | Text such as "x" or list |  |
| `params` | section |  |
| `config-version` | A whole number such as 3 |  |
| `price` | A decimal number such as 0.5 | `0.0` |
| `item` | An id such as minecraft:barrel or a bare plain |  |
| `name` | Text such as "x" |  |
| `lore` | list |  |
| `drop` | Text such as "x" |  |
| `locations` | Text such as "x" or section |  |
| `locations.provider` | `random_area`, `pool`, `near_player`, `caller`, `region`, `pregenerated` |  |
| `locations.worlds` | list | `[world]` |
| `locations.center` | section |  |
| `locations.center.x` | A whole number such as 3 | `0` |
| `locations.center.z` | A whole number such as 3 | `0` |
| `locations.radius` | A whole number such as 3 | `2000` |
| `locations.min` | section |  |
| `locations.min.x` | A whole number such as 3 | `0` |
| `locations.min.z` | A whole number such as 3 | `0` |
| `locations.max` | section |  |
| `locations.max.x` | A whole number such as 3 | `0` |
| `locations.max.z` | A whole number such as 3 | `0` |
| `locations.pool` | Text such as "x" |  |
| `locations.pick` | Text such as "x" | `weighted` |
| `locations.select` | `random`, `most_players_around`, `fewest_recent_drops` | `random` |
| `locations.ring` | A range of decimal values, such as 3..6 | `200..600` |
| `locations.permission` | Text such as "x" |  |
| `locations.offset` | A range of decimal values, such as 3..6 | `0..0` |
| `locations.region` | Text such as "x" |  |
| `locations.buffer` | A whole number such as 3 | `5` |
| `locations.source` | Text such as "x" or section |  |
| `locations.attempts` | A whole number such as 3 | `30` |
| `locations.min_from_spawn` | A whole number such as 3 | `0` |
| `locations.separation` | A whole number such as 3 | `200` |
| `locations.players_min` | A whole number such as 3 | `0` |
| `locations.biomes` | list |  |
| `locations.biomes_exclude` | list | `[]` |
| `locations.flat` | A whole number such as 3 | `2` |
| `locations.avoid` | list | `[water, lava, powder_snow, #minecraft:leaves]` |
| `locations.require_sky` | A boolean such as true |  |
| `locations.avoid_claims` | A boolean such as true | `true` |
| `cooldown` | A duration such as 30s, 20t or 1h30m | `10m` |
| `worlds` | list |  |
| `conditions` | list | `[]` |
| `announce` | section |  |
| `announce.enabled` | A boolean such as true | `true` |
| `announce.precise` | A boolean such as true | `false` |
| `announce.area` | A whole number such as 3 | `300` |
| `announce.duration` | A duration such as 30s, 20t or 1h30m |  |
| `on` | section |  |

## locations

| Key | Values | Default |
| --- | --- | --- |
| `id` | Text such as "x" |  |
| `abstract` | A boolean such as true |  |
| `extends` | Text such as "x" or list |  |
| `params` | section |  |
| `config-version` | A whole number such as 3 |  |
| `provider` | `random_area`, `pool`, `near_player`, `caller`, `region`, `pregenerated` |  |
| `worlds` | list | `[world]` |
| `center` | section |  |
| `center.x` | A whole number such as 3 | `0` |
| `center.z` | A whole number such as 3 | `0` |
| `radius` | A whole number such as 3 | `2000` |
| `min` | section |  |
| `min.x` | A whole number such as 3 | `0` |
| `min.z` | A whole number such as 3 | `0` |
| `max` | section |  |
| `max.x` | A whole number such as 3 | `0` |
| `max.z` | A whole number such as 3 | `0` |
| `pool` | Text such as "x" |  |
| `pick` | Text such as "x" | `weighted` |
| `select` | `random`, `most_players_around`, `fewest_recent_drops` | `random` |
| `ring` | A range of decimal values, such as 3..6 | `200..600` |
| `permission` | Text such as "x" |  |
| `offset` | A range of decimal values, such as 3..6 | `0..0` |
| `region` | Text such as "x" |  |
| `buffer` | A whole number such as 3 | `5` |
| `source` | Text such as "x" or section |  |
| `source.provider` | `random_area`, `pool`, `near_player`, `caller`, `region`, `pregenerated` |  |
| `source.worlds` | list | `[world]` |
| `source.center` | section |  |
| `source.center.x` | A whole number such as 3 | `0` |
| `source.center.z` | A whole number such as 3 | `0` |
| `source.radius` | A whole number such as 3 | `2000` |
| `source.min` | section |  |
| `source.min.x` | A whole number such as 3 | `0` |
| `source.min.z` | A whole number such as 3 | `0` |
| `source.max` | section |  |
| `source.max.x` | A whole number such as 3 | `0` |
| `source.max.z` | A whole number such as 3 | `0` |
| `source.pool` | Text such as "x" |  |
| `source.pick` | Text such as "x" | `weighted` |
| `source.select` | `random`, `most_players_around`, `fewest_recent_drops` | `random` |
| `source.ring` | A range of decimal values, such as 3..6 | `200..600` |
| `source.permission` | Text such as "x" |  |
| `source.offset` | A range of decimal values, such as 3..6 | `0..0` |
| `source.region` | Text such as "x" |  |
| `source.buffer` | A whole number such as 3 | `5` |
| `source.source` | Text such as "x" or section |  |
| `source.attempts` | A whole number such as 3 | `30` |
| `source.min_from_spawn` | A whole number such as 3 | `0` |
| `source.separation` | A whole number such as 3 | `200` |
| `source.players_min` | A whole number such as 3 | `0` |
| `source.biomes` | list |  |
| `source.biomes_exclude` | list | `[]` |
| `source.flat` | A whole number such as 3 | `2` |
| `source.avoid` | list | `[water, lava, powder_snow, #minecraft:leaves]` |
| `source.require_sky` | A boolean such as true |  |
| `source.avoid_claims` | A boolean such as true | `true` |
| `attempts` | A whole number such as 3 | `30` |
| `min_from_spawn` | A whole number such as 3 | `0` |
| `separation` | A whole number such as 3 | `200` |
| `players_min` | A whole number such as 3 | `0` |
| `biomes` | list |  |
| `biomes_exclude` | list | `[]` |
| `flat` | A whole number such as 3 | `2` |
| `avoid` | list | `[water, lava, powder_snow, #minecraft:leaves]` |
| `require_sky` | A boolean such as true |  |
| `avoid_claims` | A boolean such as true | `true` |

## loot

| Key | Values | Default |
| --- | --- | --- |
| `id` | Text such as "x" |  |
| `abstract` | A boolean such as true |  |
| `extends` | Text such as "x" or list |  |
| `params` | section |  |
| `config-version` | A whole number such as 3 |  |
| `rolls` | A whole number such as 3 or A range of decimal values, such as 3..6 |  |
| `guaranteed` | list | `[]` |
| `guaranteed[].item` | An id such as minecraft:barrel or a bare plain |  |
| `guaranteed[].bytes` | Text such as "x" |  |
| `guaranteed[].table` | Text such as "x" |  |
| `guaranteed[].loot` | Text such as "x" |  |
| `guaranteed[].reward` | list |  |
| `guaranteed[].amount` | A whole number such as 3 or A range of decimal values, such as 3..6 | `1` |
| `guaranteed[].name` | Text such as "x" |  |
| `guaranteed[].lore` | list |  |
| `guaranteed[].enchant` | section |  |
| `guaranteed[].icon` | An id such as minecraft:barrel or a bare plain |  |
| `guaranteed[].weight` | A decimal number such as 0.5 | `1.0` |
| `guaranteed[].rarity` | Text such as "x" | `common` |
| `guaranteed[].unique` | A boolean such as true | `false` |
| `guaranteed[].max` | A whole number such as 3 |  |
| `guaranteed[].when` | Text such as "x" |  |
| `pools` | list |  |
| `pools[].weight` | A decimal number such as 0.5 | `1.0` |
| `pools[].when` | Text such as "x" |  |
| `pools[].entries` | list |  |
| `pools[].entries[].item` | An id such as minecraft:barrel or a bare plain |  |
| `pools[].entries[].bytes` | Text such as "x" |  |
| `pools[].entries[].table` | Text such as "x" |  |
| `pools[].entries[].loot` | Text such as "x" |  |
| `pools[].entries[].reward` | list |  |
| `pools[].entries[].amount` | A whole number such as 3 or A range of decimal values, such as 3..6 | `1` |
| `pools[].entries[].name` | Text such as "x" |  |
| `pools[].entries[].lore` | list |  |
| `pools[].entries[].enchant` | section |  |
| `pools[].entries[].icon` | An id such as minecraft:barrel or a bare plain |  |
| `pools[].entries[].weight` | A decimal number such as 0.5 | `1.0` |
| `pools[].entries[].rarity` | Text such as "x" | `common` |
| `pools[].entries[].unique` | A boolean such as true | `false` |
| `pools[].entries[].max` | A whole number such as 3 |  |
| `pools[].entries[].when` | Text such as "x" |  |

## notify

| Key | Values | Default |
| --- | --- | --- |
| `id` | Text such as "x" |  |
| `abstract` | A boolean such as true |  |
| `extends` | Text such as "x" or list |  |
| `params` | section |  |
| `config-version` | A whole number such as 3 |  |
| `type` | `bossbar`, `title`, `discord_embed`, `discord_summary` |  |
| `text` | Text such as "x" |  |
| `color` | Text such as "x" |  |
| `style` | Text such as "x" |  |
| `progress` | Text such as "x" |  |
| `audience` | Text such as "x" |  |
| `title` | Text such as "x" |  |
| `subtitle` | Text such as "x" |  |
| `fade_in` | A duration such as 30s, 20t or 1h30m |  |
| `stay` | A duration such as 30s, 20t or 1h30m |  |
| `fade_out` | A duration such as 30s, 20t or 1h30m |  |
| `webhook` | Text such as "x" |  |
| `username` | Text such as "x" |  |
| `avatar_url` | Text such as "x" |  |
| `content` | Text such as "x" |  |
| `mention` | section |  |
| `mention.roles` | list |  |
| `mention.when` | Text such as "x" |  |
| `embed` | section |  |
| `embed.title` | Text such as "x" |  |
| `embed.description` | Text such as "x" |  |
| `embed.color` | Text such as "x" |  |
| `embed.url` | Text such as "x" |  |
| `embed.thumbnail` | Text such as "x" |  |
| `embed.image` | Text such as "x" |  |
| `embed.fields` | list |  |
| `embed.fields[].name` | Text such as "x" |  |
| `embed.fields[].value` | Text such as "x" |  |
| `embed.fields[].inline` | A boolean such as true | `false` |
| `embed.fields[].when` | Text such as "x" |  |
| `embed.footer` | Text such as "x" |  |
| `embed.timestamp` | Text such as "x" |  |
| `cron` | A cron expression of five fields: minute hour day-of-month month day-of-week |  |
| `period` | `day`, `week` |  |

## reveals

| Key | Values | Default |
| --- | --- | --- |
| `id` | Text such as "x" |  |
| `abstract` | A boolean such as true |  |
| `extends` | Text such as "x" or list |  |
| `params` | section |  |
| `config-version` | A whole number such as 3 |  |
| `mode` | `stepwise`, `instant`, `scatter`, `personal` | `stepwise` |
| `interval` | A duration such as 30s, 20t or 1h30m or A range of duration values, such as 0.8s..2.5s or A distribution such as normal(1.0, 0.1), uniform(2, 5) or weighted{a: 3, b: 1} | `1s..2s` |
| `first_delay` | A duration such as 30s, 20t or 1h30m or A range of duration values, such as 0.8s..2.5s or A distribution such as normal(1.0, 0.1), uniform(2, 5) or weighted{a: 3, b: 1} |  |
| `order` | `random`, `rarity_asc`, `rarity_desc`, `as_rolled` | `random` |
| `rare_last` | A boolean such as true | `false` |
| `slots` | `random`, `sequential`, `spread` | `random` |
| `placeholders` | `none`, `gray_pane` or An id such as minecraft:barrel or a bare plain | `none` |
| `waves` | list |  |
| `waves[].count` | A whole number such as 3 or `rest` |  |
| `waves[].pause` | A duration such as 30s, 20t or 1h30m |  |
| `clock` | `always`, `while_viewed`, `while_near` | `always` |
| `near_radius` | A whole number such as 3 | `6` |
| `scale` | Text such as "x" | `1` |
| `announce_rarities` | list | `[rare, epic, legendary]` |
| `sounds` | section |  |
| `sounds.each` | section |  |
| `sounds.each.s` | An id such as minecraft:barrel or a bare plain |  |
| `sounds.each.volume` | A decimal number such as 0.5 | `1.0` |
| `sounds.each.pitch` | A decimal number such as 0.5 | `1.0` |
| `sounds.rare` | section |  |
| `sounds.rare.s` | An id such as minecraft:barrel or a bare plain |  |
| `sounds.rare.volume` | A decimal number such as 0.5 | `1.0` |
| `sounds.rare.pitch` | A decimal number such as 0.5 | `1.0` |
| `scatter` | section |  |
| `scatter.spread` | A whole number such as 3 | `8` |
| `personal` | section |  |
| `personal.share` | A decimal number such as 0.5 | `1.0` |

## schedules

| Key | Values | Default |
| --- | --- | --- |
| `id` | Text such as "x" |  |
| `abstract` | A boolean such as true |  |
| `extends` | Text such as "x" or list |  |
| `params` | section |  |
| `config-version` | A whole number such as 3 |  |
| `enabled` | A boolean such as true | `true` |
| `every` | A duration such as 30s, 20t or 1h30m or A range of duration values, such as 0.8s..2.5s |  |
| `cron` | A cron expression of five fields: minute hour day-of-month month day-of-week |  |
| `windows` | list |  |
| `days` | list |  |
| `pick` | section |  |
| `conditions` | list | `[]` |
| `limits` | section |  |
| `limits.active_total` | A whole number such as 3 |  |
| `limits.active_per_world` | A whole number such as 3 |  |
| `limits.active_per_type` | A whole number such as 3 |  |
| `limits.cooldown_per_type` | A duration such as 30s, 20t or 1h30m |  |
| `on_fail` | Text such as "x" | `retry(5m, 3)` |
| `catch_up` | `skip`, `run_once` | `skip` |
| `priority` | A whole number such as 3 | `0` |
