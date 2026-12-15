# FAQ and troubleshooting

## I started a drop and it vanished at once

The built-in types have the despawn rule `when: "online < 2"` (reason `server_empty`) in `drops/templates/sky_crate.yml`.
With one player, drops end as soon as they are checked. Remove the rule while you test, or log in with a second account.
`/manna log <id>` shows the reason.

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

Yes, for the built-in types: with fewer than two players the drop ends. Change `despawn` if you want something else.

## Can a player steal everything with a fast client?

The server moves each item itself, with limits per second, per interval, per player and after the reaction time, and it
logs anomalies. See [[Anti-Stealing and Audit|Anti-Stealing-and-Audit]].

## Is Folia supported?

It loads and is written for it, but it is marked experimental; see [[Performance and Folia|Performance-and-Folia]].

## How do I report a bug?

Open an issue at [github.com/MrRoxandi/Manna/issues](https://github.com/MrRoxandi/Manna/issues) with the version of Manna,
the server software and version, the output of `/manna validate`, and the file that fails.
