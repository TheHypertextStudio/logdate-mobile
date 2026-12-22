# Running Benchmarks

## Quick Commands

Use the repo entrypoint:

```bash
./run test:bench:phone
./run test:bench:wear
./run test:bench:micro
./run perf:baseline:phone
./run perf:baseline:wear
```

Direct Gradle equivalents:

```bash
./gradlew managedPhoneBenchmark
./gradlew managedWearBenchmark
./gradlew managedMicroBenchmark
./gradlew generatePhoneBaselineProfile
./gradlew generateWearBaselineProfile
```

Use deterministic reruns for trend runs:

```bash
./gradlew managedPhoneBenchmark managedWearBenchmark managedMicroBenchmark --no-daemon --rerun-tasks
./gradlew generatePhoneBaselineProfile generateWearBaselineProfile --no-daemon --rerun-tasks
```

## Device Guidance

- Phone macrobenchmarks: use the managed `flagshipPhoneApi36` device (Pixel 9 Pro, API 36).
- Wear macrobenchmarks: use the managed `wearSmallRoundApi35` device (API 35).
- Microbenchmarks: always run on the managed `flagshipPhoneApi36` device (Pixel 9 Pro, API 36).
- Baseline Profile generation:
  - all baseline profile generation uses managed devices only

## Safety Rules

- `managed*Benchmark` tasks are mapped to managed-device group tasks and are the default.
- Connected-device benchmark runs are allowed on a named test device (`ANDROID_SERIAL`); record the device in the run ticket, because results are only comparable on the same hardware.

This repository's Android agent workflow must not target connected non-emulator devices for benchmark runs unless an explicit override is approved by the repo owner.

## How to Read Results

- Macrobenchmark results are emitted as instrumentation outputs and JSON summaries under each benchmark module.
- `perf:baseline:phone` saves `baseline-prof.txt` and `startup-prof.txt` in `app/android-main/src/main/generated/baselineProfiles`; `perf:baseline:wear` saves the watch's in `app/wear/src/main/generated/baselineProfiles`. Commit them: every release ships the committed files, and no build records them.
- Record again when a startup path, Home, search or the editor changes, or the watch's Today, capture sheet, moments or memories. Run the Android macrobenchmarks workflow with `baseline_profile` set to `phone` or `watch` to record without a local emulator. A stale profile makes the app slower to start, not broken.
- Microbenchmark results include time and allocation statistics for transcript accumulation and timeline page shaping hot paths.

## Expansion Workflow

When adding a new benchmark:

1. Add the scenario to the [Benchmark Matrix](./benchmark-matrix.md).
2. Add or reuse a helper in the relevant benchmark module.
3. Prefer launch paths and deterministic gestures before adding heavier fixture seeding.
4. If the scenario needs seeded data or complex state, document the benchmark-only hook contract in the test class and the matrix before wiring it into production code.
