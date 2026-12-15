# Installation

1. Put the plugin jar into `plugins/` of a Paper server.
2. Start the server once. Manna downloads its runtime libraries (Kotlin, the database drivers, coroutines) on the
   first start, so the server needs internet access for that start. It then copies its built-in content into
   `plugins/Manna/` and creates the SQLite database `data.db`.
3. Edit the files in `plugins/Manna/`, run `/manna validate`, then `/manna reload`.

The built-in content is copied only when `plugins/Manna/config.yml` does not exist, and a file that already exists is
never overwritten. To get a fresh copy of the examples, move your `plugins/Manna` folder aside and start again.

## Optional plugins

Each integration turns on by itself when its plugin is installed. Nothing has to be configured to enable it; see
[[Integrations]] for what each one adds.

## Updating

Replace the jar and restart. Database migrations run on start. If a migration fails, Manna reports `MN-STO-001`
and disables itself instead of working with a half-migrated database. Back up `data.db` before updating
a production server.

`/manna reload` compiles all files again and swaps them in only if there are no errors. Drops that are already
falling keep the type they were born with (see [[How Drops Work|How-Drops-Work]]).

## Permissions

`manna.admin.*` belongs to operators, `manna.player` and `manna.flare.*` to everybody.
The full list is on [[Commands and Permissions|Commands-and-Permissions]].
