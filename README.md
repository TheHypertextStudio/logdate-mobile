# LogDate

A home for your memories.

<img src="docs/images/rewind.png" width="280" alt="A weekly Rewind in LogDate on a phone">

LogDate keeps your memories as text, photos, videos, audio recordings and places. You can look back
through them on a timeline, in a media library, in search, and in Rewind, a summary of each week.
You choose what to share.

Everything is saved on your device first, so LogDate works without an account or an internet
connection. An optional LogDate Cloud account syncs your devices and keeps an encrypted backup.

## Status

LogDate isn't public yet. [Join the waitlist](https://logdate.app).

| Platform                   | Status                                                          |
| -------------------------- | --------------------------------------------------------------- |
| Android phones and tablets | Private testing on Google Play                                  |
| Wear OS                    | Private testing on Google Play                                  |
| iPhone                     | Private testing on TestFlight                                   |
| Desktop                    | Build it yourself. No camera, location or LogDate Cloud sign-in |
| Server                     | Run it yourself with [Docker](infra/selfhost/README.md)         |

## Build

Every task goes through `./run`; `./run help` lists them all. The toolchain is a JDK (17 or newer)
to start the Gradle wrapper, Android Studio with the Android SDK, and Docker for the server's
database. Xcode is needed only for iOS.

```sh
./run setup          # tools, git hooks, local.properties, Firebase configs, test dependencies
./run setup --check  # report what is missing without changing anything
```

Setup is safe to repeat. Its Firebase step downloads LogDate's Firebase configuration, which needs
access to the maintainers' Google Cloud project. Without that access, the step reports that it is
waiting on you, and you can carry on: the Android build writes a placeholder
`app/android-main/google-services.json` by itself, so debug builds compile and run with no
Firebase access. Firebase Analytics does nothing with the placeholder. The deployment environments
(`./run setup staging` and `./run setup production`) are for maintainers.

```sh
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

```sh
./gradlew :client:feature:timeline:test   # tests for one module
./run test:server                         # server tests
./run lint:check                          # ktlint
```

[Development](docs/DEVELOPMENT.md) covers the toolchain, configuration, Gradle Managed
Devices for Android tests, and the full command list. [Project setup](docs/reference/project-setup.md)
explains each setup step.

## Code

The apps and the server are written in Kotlin and share most of their code. The apps use Compose
Multiplatform, and the server uses Ktor.

| Folder        | Contents                                              |
| ------------- | ----------------------------------------------------- |
| `app`         | The Android, Wear OS and desktop apps                 |
| `iosApp`      | The iPhone app's Xcode project                        |
| `client`      | Code the apps share, with one module per feature      |
| `server`      | The server                                            |
| `shared`      | Code used by both the apps and the server             |
| `integration` | Tests that run the apps' code against the real server |

[Repository layout](docs/repository-layout.md) describes every folder.

## Documentation

- [All documentation](docs/README.md)
- [Development](docs/DEVELOPMENT.md)
- [Running your own server](infra/selfhost/README.md)
- [How branches and pull requests work here](docs/reference/standards/git-guidelines.md)

## Contributing

Bug reports and pull requests are welcome. Start with the [contributing guide](https://github.com/TheHypertextStudio/.github/blob/main/CONTRIBUTING.md).

Report security problems [privately on GitHub](https://github.com/TheHypertextStudio/logdate-mobile/security/advisories/new).

## License

[MIT](LICENSE). The AT Protocol libraries in `shared/atproto-*` use the
[Apache License 2.0](shared/atproto-licensing/).
