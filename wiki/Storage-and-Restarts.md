# Storage and restarts

## Database

SQLite is the default and needs nothing. For a network, use MariaDB or PostgreSQL with `storage.type`; see
[[Configuration]]. Tables begin with `storage.table_prefix` (`manna_`), so the database can be shared. Schema
migrations run on start; if one fails, Manna reports `MN-STO-001` and disables itself.

What is stored: active drops with their rolled loot and reveal plan, taken items, schedule state (next moment,
pause), the points of pools, Discord message ids, the audit log, and the daily statistics.

## What happens at a restart

An active drop is saved on every phase change, on every take, and in batches every `storage.flush`. On start:

| Phase at the stop | After the start |
| --- | --- |
| `scheduled`, `announced` | continues with the time that was left |
| `falling` | lands at once at the target, without the animation |
| `landed`, `opening` | `landed` with the remaining lock; the progress of a hold is reset |
| `revealing` | continues the plan from the next item; shown, untaken items stay in their slots |
| `open` | continues the timer |

The time the server was off does not count for phase timers. The one exception is `max_age`, which uses the wall clock.
The loot is never rolled again.

A drop of a type with `persist: false` is not saved and ends with `server_stop`.

An entity of Manna that is left in the world without an active drop is removed when its chunk loads.

## Backups

Back up `plugins/Manna/` (the content) and the database. The content is plain text, so keep it in git.
