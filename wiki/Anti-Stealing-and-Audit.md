# Anti-stealing and audit

Manna assumes that some players run **stealer mods**: clients that click faster than a human can. The defenses are
in the design, and they are on by default.

## The container

- It is a `virtual` inventory with its own holder and no block, so hoppers, minecarts, pistons, explosions and
  breaking do nothing.
- **Every click is cancelled.** If it is an allowed kind of take on a slot that holds loot and passes the limits, the
  **server** moves the stack to the player. The cursor is never used, which closes most item-duplication tricks.
- Dragging, double-click collecting, dropping out of the container, moving items inside it, and clicking a
  placeholder are always forbidden. Putting items in is impossible.
- A take is atomic: the slot is cleared, the entry is marked with who took it and when, and only then the item is given.
  If two players click the same slot in the same tick, the first one processed gets it.
- Items carry a hidden tag with their origin while they are in the container. An item with the tag found outside the
  container is removed and logged as `dupe_suspect`.
- A stack that does not fit in the inventory is dropped at the player's feet, owned by that player for 5 seconds.

## Limits

```yaml
container:
  take_limit:
    per_second: 3        # a token bucket per player
    min_interval: 150ms  # the shortest time between two takes
    per_player: 6        # the most items one player may take
    min_reaction: 120ms  # the shortest time from an item appearing to taking it
```

A refused take plays the refusal sound and counts for the anomaly checks.

## Anomalies

Manna **flags**, and never punishes automatically.

| Flag | Raised when |
| --- | --- |
| `fast_reaction` | `anomaly.fast_count` (3) takes were faster than `anomaly.fast_ms` (180 ms) after the item appeared |
| `rate_limited` | `anomaly.denied_count` (5) takes were refused by the limits |
| `steady_rhythm` | 6 takes in a row with intervals whose spread is under `anomaly.rhythm_ms` (15 ms): a machine rhythm |

A flag is written to the log and fires the `anomaly` event once per player and flag per drop. By default it sends a
message through `defaults.anomaly_notify` to the `staff` webhook. Tune the thresholds in [[Configuration]].

## The audit log

The log holds every phase change, opening, take (the player, a short item name, and the time since it appeared), refused
take, flare use, and admin command on a drop. It is kept for `storage.audit_days` days.

```text
/manna log <id>
/manna log player <name> [days]
```
