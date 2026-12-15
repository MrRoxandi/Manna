# Discord

Manna talks to Discord only through **webhooks**. There is no bot and no DiscordSRV, and the game never waits for
Discord: if it is unreachable, the drop goes on.

## Set up

```yaml
# config.yml
discord:
  webhooks:
    events: "env:MANNA_WEBHOOK_EVENTS"
    staff: "env:MANNA_WEBHOOK_STAFF"
  rate_limit: 5/s
  stale_after: 30m
  map_url: "https://map.example.com/#{world}:{x}:64:{z}:500:0:0:0:0:perspective"
```

Keep addresses out of the file with `env:NAME`. In the logs, a webhook address is masked.

## A live message

```yaml
# notify/drop_live.yml
config-version: 1
type: discord_embed
webhook: events
username: Manna
mention:
  roles: ["123456789012345678"]
  when: "drop.tier == 'legendary' && phase == 'announced'"
embed:
  title: "{drop.name}"
  color: "{drop.color}"
  description: "{phase.text}"
  url: "{discord.map_url}"
  thumbnail: "{drop.icon_url}"
  fields:
    - { name: "Place", value: "{area}", inline: true }
    - { name: "Status", value: "{phase.label} - {phase.left}", inline: true }
    - name: "Opened by"
      value: "{opener}"
      inline: true
      when: "opener != ''"
  footer: "Manna - {drop.id}"
  timestamp: now
```

Use it from a drop: `discord{embed=drop_live}` sends the message, and `discord{embed=drop_live, edit=true}` edits the same
message later, so one message follows the drop through its phases. If the first send failed, an edit becomes a send.

## Daily or weekly summaries

```yaml
config-version: 1
type: discord_summary
webhook: events
cron: "0 0 * * *"
period: day
embed:
  title: "Daily summary"
  description: "Drops: {stats.spawned}, looted: {stats.looted}, expired: {stats.expired}"
  fields:
    - { name: "Top takers", value: "{stats.top_takers}" }
```

## Behavior

- One send at a time per webhook; if several edits of one message are waiting, only the last is sent.
- Discord's rate limit headers and `429` answers are obeyed, and `discord.rate_limit` caps the total.
- A network error or a `5xx` is retried three times, after 2, 4 and 8 seconds. A `4xx` is not retried and logs `MN-DSC-002`.
- Unsent messages are saved when the server stops and sent on start if they are younger than `discord.stale_after`.
- `@everyone` and `@here` are always blocked. Role mentions come only from `mention.roles`, and only when `mention.when` is true.
- Long fields are cut to the limits of Discord (title 256, description 4096, field name 256, value 1024, 25 fields,
  6000 characters in all) with `...`; `MN-DSC-003` warns about it when loading.

## Anomaly reports

`defaults.anomaly_notify` names the template sent to the `staff` webhook when a player is flagged; see
[[Anti-Stealing and Audit|Anti-Stealing-and-Audit]].
