# How drops work

A **drop type** is a file in `drops/`. A **drop** is one instance of it: it has an id, a place, a phase and its own
random seed. Many drops of one type can exist at once, within the limits.

## Phases

Every drop goes through the same phases in the same order. A phase that is switched off is skipped at once, and its
`on:` events do not fire.

| Phase | What happens | Switch it off with |
| --- | --- | --- |
| `scheduled` | The point is chosen and the conditions of the type are true. | always present |
| `announced` | Players are told. A countdown runs. | `phases.announced.duration: 0` or `announce.enabled: false` |
| `falling` | The crate falls from `carrier.from_height` at `carrier.speed`. | `carrier.type: appear` |
| `landed` | The crate is on the ground; the container is locked for `lock`. | `lock: 0` |
| `opening` | A player holds or clicks to open. | `mode: none` |
| `revealing` | Items appear one by one by the reveal plan. | never off; `instant` reveals all in one step |
| `open` | Everything is revealed; the container waits to be emptied. | always present |
| `ended` | Cleanup. | always present |

If the conditions of the type turn false before the announcement ends, the drop ends with `conditions_lost`.

## Timing

Phases, reveal delays and schedules run on the real clock, not on ticks. A server running at 15 TPS does not
stretch the timers.

## The end of a drop

| Reason | Meaning |
| --- | --- |
| `looted` | the container was emptied |
| `expired` | nobody started opening within `landed.max_wait`, or the open container timed out |
| `despawn:<rule>` | a [despawn rule](Drop-Types#despawn) fired |
| `conditions_lost` | the conditions turned false before the crate fell |
| `cancelled` | `/manna stop` or the API |
| `server_stop` | the server stopped and the type has `persist: false` |
| `error` | an internal error |

Each ending fires the event `end{reason}` and cleans up: the container closes for everybody, the entities are
removed, the chunk ticket is released, map markers and temporary regions are removed, and the result is written to
the daily statistics. The cleanup is safe to repeat.

## Types and reloads

A drop lives with the compiled type it was born with. `/manna reload` does not change drops that are already
active. If you delete a type, its active drops finish normally and no new ones are created.

## Randomness

Each drop has its own seed. The loot roll, the reveal plan, the delays and the slots all come from it, so a restart
never changes loot that was already rolled.

## The log

Every phase change and every ending is written to the audit log. `/manna log <id>` shows the history of one drop.
