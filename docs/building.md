# Building and releasing

## Setup

- JDK 21
- Android SDK with `platforms;android-37.1` and `build-tools;37.0.0`, its path in `ANDROID_HOME` or as `sdk.dir` in `local.properties`

| Command | What for |
|---|---|
| `./gradlew check` | tests, lint and screenshots. GitHub runs all of it for each release, here the modules you touched are enough. |
| `./gradlew :app:assembleGithubDebug` | debug APK, needs no key |
| `./gradlew testDebugUnitTest` | tests of all Android modules. In the app only `:app:testGithubDebugUnitTest` takes `--tests`. |
| `./gradlew :app:recordRoborazziDebug` | records the reference pictures in `src/test/screenshots` |
| `./gradlew :app:assembleGithubRelease` | signed APK for GitHub |
| `./gradlew :app:assembleStoreRelease` | signed APK for F-Droid and Google Play, without the built-in update |

## Signing

Release builds need a keystore outside of the repo. `~/.gradle/gradle.properties` says where:

```properties
taktfahrplan.keystore.properties=/path/to/keystore.properties
```

`keystore.properties` itself, with `storeFile` relative to it:

```properties
storeFile=taktfahrplan-release.p12
storePassword=…
keyAlias=taktfahrplan
keyPassword=…
```

`gradle.properties` holds the SHA-256 of the certificate. `tools/release.sh` accepts no other.

**Back up the keystore.** Without it there are no more updates, and everybody has to install the app again and loses their plan.

To change the key you need the old one too. `apksigner rotate` makes a lineage that proves the old key agreed. Phones take the update, and so does the built-in one.

## Releasing

1. Raise the version in `gradle/libs.versions.toml`.
2. Refresh the schedule that comes with the app, `python3 -I tools/make_schedule.py FEED OUTPUT`, see its header.
3. Add a section for it to `CHANGELOG.md`. The app shows it with the update.
4. Push `main` to the branch `release`, `git push origin main:release`.

The workflow `Release` runs `./gradlew check` in parts and the tests on Android 14 to 16. At the same time it builds and signs the APK, checks its certificate and compares it with the last release. If all of that is green it creates a draft. The workflow `Checks` runs the tests alone, by hand and for any branch.

`tools/check_release.sh VERSION RUN` waits for the run, checks the files in the draft and prints the command to publish it.

Publish the draft, GitHub sets the tag and the app finds it. It cannot see releases of a private repo.

The workflow needs two secrets:

```sh
base64 <taktfahrplan-release.p12 | tr -d '\n' | gh secret set SIGNING_KEYSTORE
gh secret set SIGNING_PROPERTIES <keystore.properties
```

By hand it is `tools/release.sh APK CHANGELOG.md`, which checks everything and prints the command to publish. `tools/release_test.sh` tests it with throwaway keys, also on GitHub before each release.

### Test versions

A version such as `0.5.0-beta.1` is a test version. Everything else stays the same: its notes come from the section `0.5.0` in `CHANGELOG.md`, and the draft is a pre-release already. Only phones that have «Test versions» turned on in the settings get it, and they move on to `0.5.0` once that is out. Leave the mark «pre-release» as it is when you publish.

There are up to 98 of them for each version. Android installs no older version over a newer one, so whoever turns the switch off keeps the test version until a finished one is newer.
