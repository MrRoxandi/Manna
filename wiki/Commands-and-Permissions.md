# Commands and permissions

All commands start with `/manna` and complete types, drops, schedules and pools as you type.

| Command | Permission |
| --- | --- |
| `/manna start <type> [here \| at <x y z> [world] \| near <player>] [--now] [--force]` | `manna.admin.start` |
| `/manna stop <id \| all> [--keep-loot]` | `manna.admin.stop` |
| `/manna list`, `/manna packs`, `/manna info <id>`, `/manna tp <id>` | `manna.admin.list` |
| `/manna schedule list \| pause \| resume \| skip \| next <id>` | `manna.admin.schedule` |
| `/manna points add \| remove \| list \| show <pool>` | `manna.admin.points` |
| `/manna loot from-chest <table> [pool]`, `/manna loot roll <table> [N]` | `manna.admin.loot` |
| `/manna flare give <player> <flare> [amount]` | `manna.admin.flare` |
| `/manna validate`, `/manna reload` | `manna.admin.reload` |
| `/manna restart-at <HH:mm \| 30m \| cancel>` | `manna.admin.restart` |
| `/manna log <id>`, `/manna log player <name> [days]` | `manna.admin.log` |
| `/manna debug <id>`, `/manna debug perf` | `manna.admin.debug` |
| `/manna next`, `/manna notify on \| off` | `manna.player` |
| using the flare `<id>` | `manna.flare.<id>` |

`manna.admin` holds all the admin permissions and belongs to operators. `manna.player` and `manna.flare.*` belong to everybody.

## Notes

- `start` with no place uses the locations of the type. It checks the conditions of the type; `--force` skips them, but
  never `limits.max_active`. `--now` skips the announcement.
- `stop --keep-loot` applies `leftover: carry_over` instead of the rule of the type.
- `validate` compiles everything and prints the problems with the file and line, without changing anything.
  `reload` compiles and swaps the content in only when there are no errors, so a typo never takes the plugin down.
  Active drops keep their type.
- `restart-at` tells Manna when the next restart is, for `restart_soon(d)`.
- `debug perf` shows the time Manna used per tick; see [[Performance and Folia|Performance-and-Folia]].
- `loot from-chest` and `loot roll` are described under [[Loot Tables|Loot-Tables]].
