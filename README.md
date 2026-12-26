# LogDate

A home for your memories.

<img src="docs/images/rewind.png" width="280" alt="A weekly Rewind in LogDate on a phone">

LogDate keeps your memories as text, photos, videos, audio recordings and places. You can look back
through them on a timeline, in a media library, in search, and in Rewind, a summary of each week.
You choose what to share.

Everything is saved on your device first, so LogDate works without an account or an internet
connection. An optional LogDate Cloud account syncs your devices and keeps an encrypted backup.

## Get it

LogDate isn't public yet. [Join the waitlist](https://logdate.app).

| Platform                   | Status                                                          |
| -------------------------- | --------------------------------------------------------------- |
| Android phones and tablets | Private testing on Google Play                                  |
| Wear OS                    | Private testing on Google Play                                  |
| iPhone                     | Private testing on TestFlight                                   |
| Desktop                    | Build it yourself. No camera, location or LogDate Cloud sign-in |
| Server                     | Run it yourself with [Docker](infra/selfhost/README.md)         |

This repository holds the apps and the server. They are written in Kotlin and share most of their
code. [Repository layout](docs/repository-layout.md) shows where everything is.

## Build and run

Every task goes through `./run`; `./run help` lists them all. The toolchain is a JDK (17 or newer)
to start the Gradle wrapper, Android Studio with the Android SDK, and Docker for the server's
database. Xcode is needed only for iOS.

```bash
./run setup          # tools, git hooks, local.properties, Firebase configs, test dependencies
./run setup --check  # report what is missing without changing anything
```

Setup is safe to repeat. Its Firebase step downloads LogDate's Firebase configuration, which needs
access to the maintainers' Google Cloud project. Without that access, the step reports that it is
waiting on you, and you can carry on: the Android build writes a placeholder
`app/android-main/google-services.json` by itself, so debug builds compile and run with no
Firebase access. Crash reporting does nothing with the placeholder. The deployment environments
(`./run setup staging` and `./run setup production`) are for maintainers.

```bash
./run start          # PostgreSQL in Docker
./run server         # the Ktor server on http://localhost:8765
./run desktop        # the desktop app

adb devices                                  # find an emulator serial such as emulator-5554
ANDROID_SERIAL=emulator-5554 ./run android   # install and open the debug build
```

Install on an emulator only. `./run android` installs on whichever device `adb` selects, so set
`ANDROID_SERIAL` to an emulator. The server starts without cloud credentials: in development it
generates a throwaway signing secret and uses the local database that `./run start` provides, with
the connection settings from `docs/environment/.env.example`.

```bash
./gradlew :client:feature:timeline:test   # tests for one module
./run test:server                         # server tests
./run lint:check                          # ktlint
```

[`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md) covers the toolchain, configuration, Gradle Managed
Devices for Android tests, and the full command list. [`docs/reference/project-setup.md`](docs/reference/project-setup.md)
explains each setup step.

## Contributing

Bug reports and pull requests are welcome. Start with the
[contributing guide](https://github.com/TheHypertextStudio/.github/blob/main/CONTRIBUTING.md),
then read [how branches and pull requests work here](docs/reference/standards/git-guidelines.md).
[The documentation index](docs/README.md) lists the design and testing guides.

Report security problems
[privately on GitHub](https://github.com/TheHypertextStudio/logdate-mobile/security/advisories/new).

## License

[MIT](LICENSE). The AT Protocol libraries in `shared/atproto-*` use the
[Apache License 2.0](shared/atproto-licensing/).
