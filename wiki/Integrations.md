# Integrations

Each bridge turns on by itself when its plugin is installed. A word of a bridge without its plugin is reported as
`MN-BRG-001`, and only that rule is off; the rest of the type works.

| Plugin | What it adds | Example |
| --- | --- | --- |
| PlaceholderAPI | placeholders, and `papi()` in conditions | `%manna_active_count%` |
| MiniPlaceholders | placeholders for MiniMessage, and `placeholder()` | `<manna_active:1:name>` |
| CraftEngine | items in loot, and furniture as the container | `- { item: craftengine:market:ruby }` |
| ItemsAdder | items in loot | `- { item: itemsadder:market:ruby }` |
| Nexo | items in loot | `- { item: nexo:ruby }` |
| RoseLoot | loot tables as entries | `- { table: roseloot:rare }` |
| BetterModel | models as the look of a crate | `visual: { type: model, model: supply_crate }` |
| Vault | paid flares and the `money` action | `price: 25.0`, `money{amount=50} @taker` |
| WorldEdit | `paste_schematic` for arenas | `paste_schematic{file=arena.schem, undo=true} @here` |
| WorldGuard | the flags `manna-spawn` and `manna-open`, regions, `wg_region` | `wg_region{radius=8, flags="pvp=deny"}` |
| MythicMobs | guards, and `guards_alive()` | `spawn_mob{mythic=CrateGuard, count=2, radius=4}` |
| Lands, Towny, GriefPrevention, HuskClaims | points inside claims are rejected, and `claimed()` | `avoid_claims: true` |
| BlueMap, squaremap, Dynmap, Pl3xMap | markers of drops on the map | `map_marker{label=Crate, precise=false}` |
| RealisticSeasons | `season()`, `temperature()` | `season() == 'winter'` |

Use only the actions for the plugins you have. Replace the sample ids with ids from your server.

## WorldGuard

`manna-spawn` (default allow) and `manna-open` (default allow) are region flags: set `manna-spawn deny` to keep drops
out of a region, `manna-open deny` to forbid opening there. `wg_region` makes a temporary cube region around the
crate with the flags you give, and removes it when the drop ends.

## Claims

Location providers skip points inside the claims of Lands, Towny, GriefPrevention and HuskClaims. Set
`avoid_claims: false` on a provider to allow them. The condition `claimed()` is true if any connected plugin reports a
claim at the landing point. The WorldGuard flag `manna-spawn` still applies.

## MythicMobs guards

`spawn_mob{mythic=<id>, count, radius}` tags the mobs with the drop. `guards_alive()` tells whether any are left, and
`lock_until_guards_dead: true` under `phases.landed` keeps the crate locked until they are dead.

## Maps

`map_marker{icon, label, precise}` puts a marker on every installed map: the exact point with `precise=true`, otherwise
an area. It is removed when the drop ends.

## Placeholders

The list is on [[Placeholders]].
