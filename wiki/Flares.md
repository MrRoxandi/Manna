# Flares

A flare is an item that calls a drop to the player who right-clicks with it. Flares are files in `flares/`.

```yaml
config-version: 2
item: minecraft:firework_rocket
name: "<red>Signal flare"
lore:
  - "<gray>Right-click to call a rare cargo nearby"
drop: rare
locations:
  provider: caller
  offset: 20..40
cooldown: 30m
worlds: [world]
price: 25.0
conditions:
  - "dimension == 'overworld'"
  - "players_near(64) <= 6"
on:
  flare_used:
    - broadcast{msg=manna.flare_used}
  flare_denied:
    - message{msg=manna.flare_denied} @player
```

| Key | Default | Meaning |
| --- | --- | --- |
| `item` | required | the item; it carries a tag with the flare id |
| `name`, `lore` | | MiniMessage |
| `drop` | required | the drop type |
| `locations` | `{provider: caller}` | where it falls |
| `cooldown` | `10m` | per player |
| `worlds` | all | |
| `conditions` | `[]` | spawn conditions at the player's position |
| `announce` | as the type | |
| `price` | `0` | needs `config-version: 2` and Vault; a negative price is `MN-FLR-001` |
| `on` | | `flare_used` (`player`) and `flare_denied` (`player`, `reason`) |

## What happens on a right click

The checks run in this order: the permission `manna.flare.<id>`, the cooldown, the world, the conditions, the point
from the provider, the limits of the type, and the price. The first failure stops it with a message that says why. The
flare is spent **only after** the drop was created, so a refusal never costs the player an item. The price is charged after the limits
are checked; if the bank refuses or there is no economy, a paid flare is kept and no cooldown starts.

The caller of such a drop is `flare:<player>`, available as `{caller}`.

## Giving a flare

`/manna flare give <player> <flare> [amount]`, permission `manna.admin.flare`.
