# Benchmark baseline

`./gradlew :manna-benchmarks:jmh` (average time, 3 warm-up and 5 measured iterations of 1 s, one fork). The
nightly build compares its run with this table; a benchmark over its target fails it.

| Benchmark | Target | Baseline |
| --- | --- | --- |
| `machineStep100`: `DropMachine.step` for 100 drops with their deadline come | < 1 ms | 124 µs |
| `lootRoll50x9`: a table of 50 entries, 9 rolls | < 50 µs | 4.6 µs |
| `revealPlan27`: the reveal plan of 27 items | < 50 µs | 2.2 µs |
| `scheduleConditions5`: the conditions of a schedule, 5 expressions | < 10 µs | 0.7 µs |
| `pointCandidate`: one point candidate without a chunk load | < 20 µs | 1.4 µs |

The Discord embed benchmark (< 30 µs for 5 fields) arrives with the Discord module.

Recorded on Windows 11, JDK 21, a desktop CPU.
