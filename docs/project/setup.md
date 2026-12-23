# Development environment

## What is needed

- JDK 21 (Temurin)
- Android SDK with platform 37, its build tools, NDK 30.0.16248370 and platform-tools (adb)
- Python 3 for `tools/whatsnew.py` and `tools/listing.py`
- The GitHub CLI (`gh`) for pull requests and release runs

Set `JAVA_HOME` and `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) to wherever they are installed;
`GRADLE_USER_HOME` is optional. A small script that exports these for the shell keeps the
machine's global setup untouched.

## First build

```
./gradlew testDebugUnitTest lintDebug assembleDebug
python tools/whatsnew.py --check
python tools/listing.py --check
```

The debug build installs as `app.wakora.debug` next to the Play version. The lint baseline
allows only the known `CustomX509TrustManager` and `GradleDependency` findings.

## Signing

Release bundles are signed by the pipeline with secrets of the `google-play` environment (see
[RELEASING.md](../../RELEASING.md)). For a local signed build see the README. The upload key never
goes into the repository; the maintainer keeps a separate backup of it and its passwords.

## Store screenshots

Install a demo variant with its own `applicationIdSuffix` next to the Play app (do not commit
it), fill it with sample alarms, take screen recordings at 1080 x 2376 and crop them from y = 141
to 1080 x 2160. The pictures live in `distribution/listing/<locale>/images` and
`docs/screenshots`.
