# FAQ and troubleshooting

## I started a drop and it vanished at once

`/manna log <id>` shows the reason. Older copies of `drops/templates/sky_crate.yml` remove a drop at the first check
with fewer than two players online (`server_empty`). Older copies of `drops/storm.yml` also remove it as soon as there
is no thunder (`storm_over`). If you want the new defaults, remove these two `when` rules from your copies, keep the
other despawn rules, and run `/manna reload`. Updating the JAR does not overwrite your YAML.

## How do I add the new crate labels and notices to an existing server?

Back up your `plugins/Manna/` folder. Manna does not replace existing settings when you update the JAR. Merge the
following into your files; do not copy a stock file over a customized one.

1. In `drops/templates/sky_crate.yml`, remove the old `server_empty` rule and use
   `text: "{drop.name}<reset><newline>{phase.hint}"` and `offset_y: 0.65` in the existing `carrier.hologram` map.
2. In `drops/storm.yml`, remove the `storm_over` rule, keep the thunder condition and harmless lightning action, and
   add `countdown{at=30s}: ~` under `on:` so the 30-second announcement does not fire twice.
3. Merge the `phase` hints and new `manna` text keys from the
   [English and Russian examples](https://github.com/MrRoxandi/Manna/tree/main/docs/examples/lang) into your language
   files. If you have no `lang/ru.yml`, you can copy the Russian file as-is. Player messages use the client language
   when a matching file exists; shared holograms use the server language.
4. Append the new `looted`, `despawn` and `end` actions from the
   [template example](https://github.com/MrRoxandi/Manna/blob/main/docs/examples/drops/templates/sky_crate.yml) to the
   relevant lists in your template. Keep any existing actions. If you want the new countdown bar text, set
   `text: manna.countdown_bar` in `notify/countdown_bar.yml`.

Run `/manna validate`, then `/manna reload`. Test with a **new** drop: drops already running keep their old type.

## `/manna start` says the conditions are false

Use `--force` to skip the conditions of the type; they are in the file of the type under `conditions`. `--force` never
skips `limits.max_active`.

## The schedule never fires

The built-in schedule has `enabled: false`. Set it to `true`, then `/manna reload`. Then check `/manna schedule next <id>`:
it shows the time, the state of the limits, and the type that would be chosen. A schedule with `windows` waits for its
window, and the time zone is `timezone` in `config.yml`.

## "No point found" (`MN-LOC-001`)

The log lists how many candidates each check dropped. The usual causes: `players_min` is higher than the number of players
online, the area is mostly ocean, the claims cover the area, or the terrain is too uneven for `flat`.

## The first start takes minutes

Manna downloads its libraries on the first start. The server needs internet for that start, and later starts are quick.

## My reload did nothing

A reload with an error leaves the old content active and prints the error. Run `/manna validate`. Drops that are already
active never change type.

## Do players have to be online when the crate falls?

No minimum online count is checked after a drop starts with the current built-in template. A type can still
require a minimum number of players to start, and a crate left alone expires normally.

## Can a player steal everything with a fast client?

The server moves each item itself, with limits per second, per interval, per player and after the reaction time, and it
logs anomalies. See [[Anti-Stealing and Audit|Anti-Stealing-and-Audit]].

## Is Folia supported?

It loads and is written for it, but it is marked experimental; see [[Performance and Folia|Performance-and-Folia]].

## How do I report a bug?

Open an issue at [github.com/MrRoxandi/Manna/issues](https://github.com/MrRoxandi/Manna/issues) with the version of Manna,
the server software and version, the output of `/manna validate`, and the file that fails.
