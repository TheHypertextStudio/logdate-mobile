# Vendored libraries

These files are release assets of [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), the
on-device speech recognition library, which is licensed under the Apache License 2.0. Its
project publishes them on its GitHub releases page and not to a Maven repository, so they are
committed here and referenced by path from the build files.

| File                                           | Release | Used by                                        | SHA-256                                                            |
| ---------------------------------------------- | ------- | ---------------------------------------------- | ------------------------------------------------------------------ |
| `sherpa-onnx-2.0.4.aar`                        | v2.0.4  | `:client:feature:speechrecognition` (Android)  | `1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc` |
| `sherpa-onnx-jvm-2.0.4.jar`                    | v2.0.4  | `:client:media` (desktop)                      | `fcafcfc2f038d3b6837f6169fb1a1ff58fa67d75dc1461b0045a9f40669df899` |
| `sherpa-onnx-native-lib-osx-aarch64-2.0.4.jar` | v2.0.4  | `:client:media` (desktop, macOS Apple silicon) | `6c5236d7304ccbd48440b415e5da5e8e9f38b0f1be46a297e703ed2399202b92` |
| `sherpa-onnx-native-lib-linux-x64-2.0.4.jar`   | v2.0.4  | `:client:media` (desktop, Linux x64 and CI)    | `86cf220f4020e0a921066a6cc0b20b35d706d560f1ef1b6071da0f72f7662fbf` |

Each checksum equals the digest GitHub reports for the asset of the same name on that release.
To check a file:

```bash
shasum -a 256 libs/sherpa-onnx-2.0.4.aar
```

The desktop native libraries cover macOS on Apple silicon and Linux x64 so on-device transcription
and native JNI regression tests run on developer Macs and in Linux CI.

To move to a newer release, download the four assets from the release page, replace the files,
update the file names in `client/feature/speechrecognition/build.gradle.kts` and
`client/media/build.gradle.kts`, and update this table.
