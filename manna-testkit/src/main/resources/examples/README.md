# Manna config examples

The reference format. Tests load this folder as fixtures (`syncExamples` keeps the copies in step) and `validateContent` compiles it without errors or warnings. The built-in content of the plugin (P1-11) is assembled from these files.

| File | What it shows |
| --- | --- |
| `config.yml` | storage, limits, anomaly thresholds, webhooks through `env:`, constants |
| `drops/templates/sky_crate.yml` | an abstract template: `params`, carrier, container, phases, despawn, `on:` handlers with Discord and a boss bar |
| `drops/common.yml` | opening by click (`mode: none`), no lock |
| `drops/rare.yml` | per-type cooldown, conditions on online and TPS |
| `drops/legendary.yml` | the `tense` plan, `per_player`, `contest: pause`, `carry_over`, appending to `land+:` |
| `drops/storm.yml` | the `appear` carrier, despawn when the storm ends (`despawn+:`) |
| `loot/*.yml` | weighted pools, `guaranteed`, nested tables, `unique`, `max`, `when`, a reward command |
| `reveals/steady.yml`, `tense.yml` | even reveal; waves, placeholders, `while_viewed`, `scale`, `rare_last` |
| `schedules/evening.yml`, `friday.yml` | `every` in a window with weight formulas and limits; cron with `wait_until_true` |
| `locations/wilds.yml`, `arena.yml` | a random area with checks; a point pool |
| `notify/*.yml` | boss bar, live Discord embed with a role mention by condition, daily summary, staff notification |
| `flares/signal_flare.yml` | a flare with an offset ring, cooldown and conditions |
| `lang/en.yml`, `lang/ru.yml` | message keys, phase labels and hologram hints |
