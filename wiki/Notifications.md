# Notifications

Notifications are files in `notify/`. A drop uses them through the actions `bossbar`, `title`, `message`, `discord`
and the others (see [[Events and Actions|Events-and-Actions]]); the text of messages comes from `lang/`.

| `type` | Keys |
| --- | --- |
| `bossbar` | `text`, `color`, `style` (`progress`, `notched_10`, ...), `audience` (`all`, `world`, `radius:N`) |
| `title` | `title`, `subtitle`, `fade_in`, `stay`, `fade_out`, `audience` |
| `discord_embed` | see [[Discord]] |
| `discord_summary` | see [[Discord]] |

A boss bar fills according to the time remaining in the current phase. Without a deadline, it stays full.

```yaml
# notify/countdown_bar.yml
config-version: 1
type: bossbar
text: manna.countdown_bar
color: yellow
style: notched_10
audience: world
```

The countdown bar shows during `announced` and `falling` and disappears on `land`.

## Texts and languages

Texts are keys of `lang/<language>.yml` or literal MiniMessage. A player gets the file for their client language if
there is one, otherwise the `language` of `config.yml`. Shared holograms and boss bars use the server language.
English (`en`) and Russian (`ru`) are bundled for new installations. A missing message key is `MN-NTF-001`.

```yaml
manna:
  announce: "{drop.name}<reset> <gray>arrives near <white>{area}<gray> in <white>{phase.left}<gray>."
  countdown_bar: "{drop.name}<reset> <gray>· <white>{area} <gray>· <yellow>{phase.left}"
phase:
  landed:
    label: "Locked"
    hint: "<gold>Unlocks in {phase.left}"
    ready: "<green>Right-click to open"
    guarded: "<gold>Defeat the guards to unlock"
```

The substitutions `{...}` are listed under [[Events and Actions|Events-and-Actions]].

## Where drops are announced

`announce.precise: false` (the default) gives players a side of the world and a rounded distance, like
`north-east, ~1200`, computed from the center of a square of `announce.area` blocks. The center is shifted by the seed, so the
exact point cannot be calculated. `precise: true` gives the point.

## Players can opt out

`/manna notify off` mutes the broadcast messages for that player. The personal ones, such as the hold bar and a
refused take, still show.

## Compass

The action `give_compass` gives a compass that points at the nearest active drop, or at one drop. It refreshes every
two seconds. After the drop ends it points to the next one or disappears, as `compass.on_end` says (`next` or `remove`).
