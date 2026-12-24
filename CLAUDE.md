# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Veto is a personal-use Android app blocker (Kotlin, Compose, single `:app` module, minSdk 26). It is fully local: no login, backend, or network. UI text, code comments, logs, and some identifiers (e.g. `BlockDecision.Allow.Reason.NAO_BLOQUEADO`) are in Brazilian Portuguese; keep new code consistent with that.

## Known gap: a fresh checkout does not build

`.gitignore` excludes `*.xml` and `*.jar`, so these files were never committed:

- `app/src/main/AndroidManifest.xml` and all of `app/src/main/res/` (the code uses many `R.string.*` entries, and the accessibility service needs its XML config)
- `gradle/wrapper/gradle-wrapper.jar` (`./gradlew` fails with `ClassNotFoundException: GradleWrapperMain`)

Until they are restored and the ignore rules narrowed, none of the commands below work. Check whether they exist before debugging a build failure. New XML files are also silently ignored by git. Remove this section once fixed.

## Commands

```bash
./gradlew :app:assembleDebug              # APK in app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest          # JVM unit tests
./gradlew :app:testDebugUnitTest --tests "com.veto.app.domain.BlockDecisionEngineTest"
./gradlew :app:lint
./gradlew :app:connectedDebugAndroidTest  # needs a device/emulator
./gradlew :app:assembleRelease            # R8 + resource shrinking; needs signing config

adb logcat -s VetoAppMonitor VetoBootReceiver VetoPackageReceiver VetoDeviceAdmin
```

- `--tests` matches the Kotlin package, not the directory. Some tests in the root test folder declare another package: `LockOverlayViewModelTest` and `SetupViewModelTest` are in `com.veto.app.ui`, `SecurityUtilsTest` is in `com.veto.app.util`.
- `gradle.properties` hardcodes `org.gradle.java.home` to a Windows JDK 17 path. Override it on other machines; it also applies inside the Linux containers of `docker-compose.yml` (profiles `build`, `test`, `lint`), whose image installs no Android SDK.
- Release signing reads `keystore.properties` at the repo root (`storeFile`, `keyAlias`, `storePassword`, `keyPassword`); `VETO_STORE_PASSWORD` / `VETO_KEY_PASSWORD` override the passwords.

## Architecture

### Blocking flow

1. `AppMonitorService` (an `AccessibilityService`) receives `TYPE_WINDOW_STATE_CHANGED` and acts only when the foreground package changes, with a 2s per-package debounce.
2. It collects facts into a `BlockRequest` and calls `BlockDecisionEngine.decide()`. All block/allow rules live in this pure Kotlin object (`domain/`, no Android dependencies), including the never-block list of system packages. Put rule changes there, not in the service. The order of its checks is deliberate and documented in the KDoc.
3. On `Block`, it starts `LockOverlayActivity`. Despite the name this is an Activity, not an overlay window. The overlay permission (`SYSTEM_ALERT_WINDOW`) is required because it exempts the app from Android 10+ Background Activity Launch limits, which otherwise drop `startActivity` silently.
4. On success, `LockOverlayViewModel` invokes its `onUnlock` callback, which reaches the service through the static `AppMonitorService.instance?.onAppUnlocked()`. The service records an unlock window in memory and persists it so it survives process death.

`PendingPermission` means the app is blocked but a permission is missing: the service logs it and does not open the lock screen. `MainViewModel.protectionStatus` shows the matching state in the UI. The app must never claim protection is active when it is not.

The system rebinds the accessibility service after boot. `BootReceiver` intentionally does not start it, since doing so crashed the app.

### Persistence

`VetoRepository` stores everything in SharedPreferences (the README's mention of DataStore is outdated): one JSON blob under `app_data` (lock config, blocked apps, setup step) plus `unlocked_windows`.

- Several instances coexist: `VetoApplication.repository` for the UI, and separate ones in `AppMonitorService` and `PackageChangeReceiver`. Each keeps its `StateFlow`s in sync through a preference change listener, so don't cache state outside those flows.
- Writes use `commit()`, not `apply()`, so that the listener has fired before the suspend function returns and navigation cannot race the write.
- `saveLockConfig` replaces the whole `LockConfig`; copy from the current config rather than a stale snapshot.
- A new `LockConfig` field must also be added to the private `AppData` class and both of its mapping functions, or it is silently not persisted.

### UI

There is no DI framework: ViewModels are built by hand-written factories in `MainActivity.kt` and `LockOverlayActivity.kt`. `MainActivity` shows `PinGateScreen` before the `setup`/`main`/`settings` nav graph once a lock is configured. System permissions are re-read on resume, as Android does not notify the app when they change.

The progressive lockout policy (30s at the 5th failed attempt, up to 30min from the 9th) is duplicated in `PinGateViewModel` and `LockOverlayViewModel`, sharing the persisted counters in `LockConfig`. Change both together.

### Testing seams

- `VetoRepository(context, injectedPrefs)` takes a `FakeSharedPreferences`.
- `MainViewModel` and `SetupViewModel` take a `PermissionChecker` (`FakePermissionChecker` in tests) and an `ioDispatcher`.
- The two lock ViewModels take a `TimeSource`. With a frozen `TestTimeSource` the lockout countdown never ends, so tests must cancel `lockoutJob`.

`AUDIT_AND_FIX_PLAN.md` is a historical bug audit. Its checkboxes are all unticked, but many of the fixes are already in the code; verify against the source before acting on it.
