# config.yml

`plugins/Manna/config.yml` holds the settings of the plugin itself. The complete list of keys with their defaults is
generated from the code: [[Reference-Keys]] (section `config`).

```yaml
config-version: 1
language: en
timezone: Europe/Berlin

storage:
  type: sqlite
  file: data.db
  flush: 5s
  audit_days: 30

limits:
  max_active: 100

checks:
  period: 20t
  schedule_poll: 30s

perf:
  soft-limit: 30ms

anomaly:
  fast_ms: 180ms
  fast_count: 3
  denied_count: 5
  rhythm_ms: 15ms

discord:
  webhooks:
    events: "env:MANNA_WEBHOOK_EVENTS"
    staff: "env:MANNA_WEBHOOK_STAFF"
  rate_limit: 5/s
  stale_after: 30m
  map_url: "https://map.example.com/#{world}:{x}:64:{z}:500:0:0:0:0:perspective"

defaults:
  anomaly_notify: staff_anomaly

constants:
  wilds_radius: 3000
```

## Language and time zone

`language` is the default language of messages; a player whose client uses another language that has a file in
`lang/` gets that file. `timezone` is the zone of schedule windows, cron expressions and the daily counters; if you
leave it out, the zone of the server is used.

## Storage

| Key | Meaning |
| --- | --- |
| `storage.type` | `sqlite` (default), `mariadb` or `postgresql` |
| `storage.file` | the SQLite file inside `plugins/Manna` |
| `storage.host`, `port`, `database`, `user`, `password` | a MariaDB or PostgreSQL server; the password may be `env:NAME` |
| `storage.pool.size` | the connection pool size (SQLite always writes through one connection) |
| `storage.table_prefix` | a prefix for the tables when the database is shared; default `manna_` |
| `storage.flush` | how often changes are written in one batch |
| `storage.audit_days` | how long the log of each drop is kept |

Phase changes and every taken item are written at once; the rest is written in batches every `flush`.

## Limits and checks

| Key | Meaning |
| --- | --- |
| `limits.max_active` | the hard cap of active drops, whatever starts them; `/manna start --force` does not bypass it |
| `checks.period` | how often despawn rules and the players around a drop are checked |
| `checks.schedule_poll` | how often a schedule waiting with `wait_until_true` checks again |
| `perf.soft-limit` | past this much work in one tick, optional work moves to the next tick and `MN-PERF-001` is logged |

## Anomaly thresholds

See [[Anti-Stealing and Audit|Anti-Stealing-and-Audit]].

## Environment variables

A text value `env:NAME` in `config.yml` is replaced by the environment variable `NAME`. Use it for webhook addresses
and database passwords so that the file can be shared. A missing variable becomes an empty string.

## Constants

`constants` are values you can use as `${name}` in every content file, such as `${wilds_radius}` in a location.
