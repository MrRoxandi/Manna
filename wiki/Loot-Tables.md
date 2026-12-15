# Loot tables

A loot table is a file in `loot/`. A drop type refers to it by id (`loot: rare`) or writes it in place.

```yaml
config-version: 1
rolls: 5..7
guaranteed:
  - { item: minecraft:golden_apple, amount: 2 }
pools:
  - weight: 60
    entries:
      - loot: common
  - weight: 35
    entries:
      - { item: minecraft:diamond, amount: 1..3, rarity: rare }
      - { item: minecraft:ender_pearl, amount: 2..4, rarity: uncommon }
      - item: minecraft:iron_sword
        enchant: { sharpness: 3, unbreaking: 2 }
        rarity: rare
  - weight: 5
    entries:
      - { item: minecraft:totem_of_undying, rarity: epic, unique: true }
```

## How a roll works

1. The table rolls `rolls` entries. `rolls` is a number or a range.
2. For each one, a **pool** is chosen by `weight` among the pools whose `when` is true (or has none).
3. Inside the pool an **entry** is chosen by its `weight` (1 by default), and its `amount` is rolled.
4. `guaranteed` entries are added on top, always.

The loot is rolled **once**, when the crate lands, from the seed of the drop, and is stored in the database. A restart
never rolls it again. A stack larger than the item's maximum is split into several entries.

## Entries

An entry has exactly one source. A missing source or several sources is `MN-LOOT-004`.

| Source | Keys | Notes |
| --- | --- | --- |
| `item: minecraft:diamond` | `amount`, `name`, `lore`, `enchant` | vanilla items; `name` and `lore` take MiniMessage. Items of CraftEngine, ItemsAdder and Nexo are written as `craftengine:ns:id`, `itemsadder:ns:id`, `nexo:id` |
| `bytes: "..."` | `amount` | a Base64 serialized item stack with all its components; see below |
| `table: roseloot:id` | | a RoseLoot table; it gives 0 or more items |
| `loot: id` | | another Manna table, nested up to 4 deep; a cycle is `MN-REF-002` |
| `reward:` | `icon`, `name` | a list of actions run for the taker instead of giving an item |

Keys of every entry:

| Key | Default | Meaning |
| --- | --- | --- |
| `weight` | `1` | the chance inside the pool |
| `rarity` | `common` | `common`, `uncommon`, `rare`, `epic`, `legendary`; affects the order of the reveal, announcements and the statistics |
| `unique` | `false` | at most once per drop |
| `max` | | at most this many times per drop |
| `when` | | an expression in the [[drop context|Conditions-and-Expressions]], checked at the time of the roll |

### Rewards

```yaml
- reward:
    - "money{amount=500} @taker"
    - "message{msg='<gold>You found a bonus'} @taker"
  icon: minecraft:gold_ingot
  name: "<gold>500 coins"
  rarity: epic
```

The reward lies in the window as the icon. When somebody takes it, the actions run with that player as `taker` and no
item reaches the inventory.

### Building a table from a chest

Stand in front of a chest or barrel and run `/manna loot from-chest <table> [pool]`. The contents are saved to
`loot/<table>.yml` as `bytes` entries with every component (enchantments, names, custom data). The comments of an
existing file are kept.

## Testing a table

`/manna loot roll <table> [N]` rolls N times (1000 by default) at the current server state, and prints the average
count and how often each entry and each rarity came up. It is the same roll the game makes.

## Diagnostics

`MN-LOOT-001` (no entries), `MN-LOOT-002` (bytes cannot be decoded), `MN-LOOT-003` (the item is unknown to its provider),
`MN-LOOT-004` (zero or several sources). See [[Diagnostics]].
