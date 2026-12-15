# Locations

A location provider decides **where** a drop falls. It is a file in `locations/` or an object in place
(`locations: wilds`). If no point is found, `MN-LOC-001` is logged with the reasons, and the schedule's `on_fail`
applies.

```yaml
config-version: 1
provider: random_area
worlds: [world]
center: { x: 0, z: 0 }
radius: ${wilds_radius}
attempts: 30
min_from_spawn: 400
separation: 250
biomes_exclude: ["#minecraft:is_ocean", "#minecraft:is_river"]
flat: 2
avoid: [water, lava, powder_snow, "#minecraft:leaves"]
require_sky: true
avoid_claims: true
```

## Providers

| `provider` | What it does | Own keys |
| --- | --- | --- |
| `random_area` | tries up to `attempts` random points in a circle or rectangle | `center`, `radius`, or `min` / `max` as `{x, z}` |
| `pool` | picks a point you saved with `/manna points add <pool> <name>` | `pool`, `pick` (`weighted`, `random`, `round_robin`) |
| `near_player` | picks a player, then a point in a ring around them | `select` (`random`, `most_players_around`, `fewest_recent_drops`), `ring` (`200..600`), `permission` |
| `caller` | the point of whoever called (a flare or `/manna start here`) | `offset` (`0..0`) |
| `region` | a WorldGuard region | `region` |
| `pregenerated` | keeps a buffer of checked points, searched in the background | `buffer` (5), `source` |

## Checks of a candidate

The checks run in this order, cheapest first. A point that fails one is dropped.

1. the world is loaded and listed in `worlds`; the point is inside the world border;
2. the distance from the world spawn is at least `min_from_spawn`;
3. the distance from other active drops is at least `separation` (200 by default);
4. no player is closer than `players_min`, if you set it;
5. the chunk loads (asynchronously), and the surface is found on the highest block that stops motion, ignoring leaves;
6. the biome is in `biomes` and not in `biomes_exclude`;
7. the ground is flat enough: the height difference over the 3x3 area is at most `flat`;
8. the block is not in `avoid` (a block id or a `#tag`);
9. the sky is open, if `require_sky` (the default for `sky_fall`);
10. no claim of Lands, Towny, GriefPrevention or HuskClaims covers the point, unless `avoid_claims: false`;
11. WorldGuard flag `manna-spawn` allows it.

`pool` points skip the terrain checks, since an admin placed them on purpose.

The point is the top solid block plus one. Replaceable blocks such as grass are left alone and the crate is drawn on top.

## Pools of points

```text
/manna points add arena gate
/manna points list
/manna points show arena
/manna points remove arena gate
```

`/manna points add <pool> <name>` saves the place where you stand under that name; adding the same name again moves it.
The points are kept in the database, so they survive restarts and are shared by every type that uses the pool.

## The caller

`caller` is used by [[Flares]]. The check of the point runs as for any other; if it fails, the flare is not spent.

## Keys on every provider

| Key | Default |
| --- | --- |
| `worlds` | `[world]` |
| `attempts` | `30` |
| `min_from_spawn` | `0` |
| `separation` | `200` |
| `players_min` | `0` |
| `biomes`, `biomes_exclude` | all, none |
| `flat` | `2` |
| `avoid` | `[water, lava, powder_snow, "#minecraft:leaves"]` |
| `require_sky` | `true` for `sky_fall` |
| `avoid_claims` | `true` |
