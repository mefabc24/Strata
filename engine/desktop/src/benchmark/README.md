# Render benchmark

Measures the CPU time and allocations of `IsoWorldView.render()` and of sprite picking for reproducible worlds. It is a developer tool: it is not published and not part of the tests.

```shell
./gradlew :engine:desktop:renderBenchmark
./gradlew :engine:desktop:renderBenchmark --args="--scenario 256/1200/300 --csv build/render.csv"
```

The benchmark opens a hidden 1280x720 window without VSync and prints a Markdown table.

| Option | Default | Meaning |
|---|---|---|
| `--scenario <text>` | all | Runs scenarios whose name contains the text; may be repeated |
| `--iterations <n>` | `3` | Measured runs per scenario, each in a newly created world |
| `--warmup-seconds <s>` | `4` | Unmeasured run before every scenario, so its code is compiled |
| `--csv <file>` | none | Writes every sample to a file |

Scenario names contain map size, number of objects and number of moving entities. Worlds, routes, cameras and picked positions come from fixed seeds and are identical in every run. Simulation, camera placement and waiting for the GPU are not measured.

| Series | Measures |
|---|---|
| `first frame` | The first frame of a new world, including the initial object order |
| `frame` | A frame after the entities moved |
| `place`, `relocate`, `remove` | The frame after changing one building |
| `pick ...` | One sprite-accurate pick |

## Comparing two versions

Results depend on the computer, the JVM and everything else that is running, so only runs from the same machine under the same conditions are comparable. Check out both versions side by side with identical benchmark sources and measure each scenario with one version directly after the other. The harness uses public engine API only. It can therefore be copied to an older version together with its source set in `build.gradle.kts`.
