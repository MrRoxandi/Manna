# Quick start

The built-in content has four drop types, `common`, `rare`, `legendary` and `storm`. They are built on the
`sky_crate` template and use the loot tables `common`, `rare` and `legendary`, the reveal plans `steady` and
`tense`, and the location provider `wilds`.

## Try a drop

```text
/manna start common here
/manna list
/manna info <id>
/manna stop all
```

`/manna start <type> here` drops a crate where you stand. Use `at <x> <y> <z> [world]` for a point and `near <player>`
for a spot around a player. Add `--now` to skip the announcement and `--force` to skip the conditions of the type.

> **Trying it alone?** The built-in types remove a drop when fewer than two players are online, with the rule
> `when: "online < 2"` in `drops/templates/sky_crate.yml`. Delete that rule and run `/manna reload` to test on an
> empty server.

A drop needs a player to open it: look at the crate and hold the click for 8 seconds (`legendary`) or click it
once (`common`). Items appear in the window one after another, and a click takes an item.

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
