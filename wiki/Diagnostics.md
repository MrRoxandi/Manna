# Diagnostics

`/manna validate` and the console on load print diagnostics with a code. Errors stop a reload (the old content stays
active), warnings do not.

| Code | Level | Meaning |
| --- | --- | --- |
| `MN-REF-001` | error | a reference to an object of another category that does not exist |
| `MN-REF-002` | error | a loop of nested loot tables |
| `MN-SCH-001` | error | a schedule has neither `every` nor `cron`, or both |
| `MN-SCH-002` | warning | all weights of `pick` are statically zero |
| `MN-COND-001` | error | a function or variable is not available in this context |
| `MN-LOC-001` | warning (runtime) | no point was found within `attempts`; the reasons are logged |
| `MN-LOC-002` | error | a world in `worlds` does not exist |
| `MN-LOOT-001` | error | a loot table has no entries |
| `MN-LOOT-002` | error | `bytes` cannot be decoded into an item |
| `MN-LOOT-003` | warning | the item is unknown to its provider |
| `MN-LOOT-004` | warning | an entry has several sources or none |
| `MN-REV-001` | warning | the most loot is larger than the slots of the container; the reveal will wait |
| `MN-CAR-001` | error | `from_height` is 0 or less, or above the world border |
| `MN-FLR-001` | error | the price of a flare is negative or not finite |
| `MN-BRG-001` | warning | a word of a bridge is used without its plugin |
| `MN-DSC-001` | error | an unknown webhook name |
| `MN-DSC-002` | warning (runtime) | Discord answered with a 4xx |
| `MN-DSC-003` | warning | an embed is longer than Discord allows and will be cut |
| `MN-NTF-001` | warning | a key is missing from the language file |
| `MN-PERF-001` | warning (runtime) | `perf.soft-limit` was exceeded |
| `MN-PERF-002` | warning (runtime) | `limits.max_active` was reached |
| `MN-STO-001` | error (runtime) | a database migration failed; the plugin disables itself |

Codes starting with `QL-` come from Quill, the library under the configuration language: for example `QL-ACT-014` for
an unknown substitution and `QL-CFG-040` for a missing pack requirement.
