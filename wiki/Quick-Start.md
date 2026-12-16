# Quick start

The built-in content has four drop types, `common`, `rare`, `legendary` and `storm`. They are built on the
`sky_crate` template and use the loot tables `common`, `rare` and `legendary`, the reveal plans `steady` and
`tense`, and the location provider `wilds`.

## Try a drop

```text
/manna start common here --force
/manna list
/manna info <id>
/manna stop all
```

`/manna start <type> here` drops a crate where you stand. Use `at <x> <y> <z> [world]` for a point and `near <player>`
for a spot around a player. Add `--now` to skip the announcement and `--force` to skip the conditions of the type.

For the lightning example, run `/manna start storm here --force` when testing without thunder. It is announced for
30 seconds and appears with a harmless lightning strike. Without `--force`, thunder is required to start it;
clear weather does not despawn a crate that already landed. If an older installation still removes it, see [[FAQ]].

Read the label over the crate: it tells you whether the crate is locked, ready, being opened, revealing loot,
or open. Right-click a ready crate. The `common` example opens at once; the others show an opening bar while you
stay close and keep looking at the crate. Loot appears one item at a time.

## Turn on the schedule

The schedule `evening` is off. Open `plugins/Manna/schedules/evening.yml`, check the windows and the types in `pick`,
set `enabled: true` and run `/manna reload`. Read [[Schedules]] first: it explains `every`, windows, limits and
what happens when a start fails.

## Change what falls

1. Copy `drops/common.yml` to `drops/mycrate.yml` and change `name`, `tier` and `loot`.
2. Copy `loot/common.yml` to `loot/mycrate.yml` and list your items. The command
   `/manna loot from-chest <table>` builds a table from the chest you look at.
3. Run `/manna validate`. It prints every problem with the file and line.
4. Run `/manna reload`, then `/manna start mycrate here`.

Test a loot table without spawning anything: `/manna loot roll mycrate 1000` rolls it a thousand times and shows the
average count and the frequency of each entry and rarity.

## Next steps

- [[Drop Types|Drop-Types]] explains every key of a drop file.
- [[Recipes]] has ready setups for PvP, anarchy, PvE and event servers.
- [[FAQ]] answers the usual first questions.
