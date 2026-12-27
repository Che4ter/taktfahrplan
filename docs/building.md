# Building and releasing

## Setup

- JDK 21
- Android SDK with `platforms;android-37.1` and `build-tools;37.0.0`, its path in `ANDROID_HOME` or as `sdk.dir` in `local.properties`

| Command | What for |
|---|---|
| `./gradlew check` | tests, lint and screenshots, has to pass before each commit |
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
4. Run `./gradlew check`, the workflow does not.
5. Push `main` to the branch `release`, `git push origin main:release`.
6. Wait for the workflow `Android versions`, which runs the tests on Android 14 to 16.

The workflow `Release` builds and signs the APK, checks its certificate, compares it with the last release and creates a draft. Publish the draft, GitHub sets the tag and the app finds it. It ignores pre-releases, and cannot see releases of a private repo.

It needs two secrets:

```sh
base64 <taktfahrplan-release.p12 | tr -d '\n' | gh secret set SIGNING_KEYSTORE
gh secret set SIGNING_PROPERTIES <keystore.properties
```

By hand it is `tools/release.sh APK CHANGELOG.md`, which checks everything and prints the command to publish. `tools/release_test.sh` tests it with throwaway keys.
