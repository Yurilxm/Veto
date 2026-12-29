# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Veto is a personal-use Android app blocker (Kotlin, Compose, single `:app` module, minSdk 26). It is fully local: no login, backend, or network. UI text, code comments, logs, and some identifiers (e.g. `BlockDecision.Allow.Reason.NAO_BLOQUEADO`) are in Brazilian Portuguese; keep new code consistent with that.

## Commands

```bash
./gradlew :app:assembleDebug              # APK in app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest          # JVM unit tests
./gradlew :app:testDebugUnitTest --tests "com.veto.app.domain.BlockDecisionEngineTest"
./gradlew :app:lint
./gradlew :app:connectedDebugAndroidTest  # needs a device/emulator
./gradlew :app:assembleRelease            # R8 + resource shrinking; needs signing config

adb logcat -s VetoAppMonitor VetoUsageMonitor VetoPackageReceiver VetoDeviceAdmin
```

- The Gradle build needs JDK 17 via `JAVA_HOME`. Gradle and AGP versions are kept equal to the `scanner-inteligente` project so both share one cache in `~/.gradle`.
- `connectedDebugAndroidTest` runs on every connected device and uninstalls the app at the end, wiping its data. With a phone plugged in, set `ANDROID_SERIAL=emulator-5554` (or the emulator in use).
- `scripts/gerar-release.ps1` creates the signing key outside the repo (`%USERPROFILE%\.veto`) and builds the signed release; the password is prompted for and never stored. The build looks for `keystore.properties` in `VETO_KEYSTORE_PROPERTIES`, the repo root, then `~/.veto`; passwords can come from `VETO_STORE_PASSWORD` / `VETO_KEY_PASSWORD`. Without a key `assembleRelease` fails at packaging; `:app:minifyReleaseWithR8` still checks R8. The script must stay UTF-8 with BOM (PowerShell 5.1).

## Architecture

### Blocking flow

1. `AppMonitorService` (an `AccessibilityService`) forwards `TYPE_WINDOW_STATE_CHANGED` package/class names to `BlockMonitor`. It never reads window content; keep it that way (see "Banking apps").
2. `BlockMonitor` (`domain/`, JVM-testable) tracks the foreground app and re-evaluates on every window change. An unlocked app (`VetoRepository.appInUse`, memory only) stays free until the user leaves it: another app, home/Recents (both are launcher events), Veto itself, or screen off. The optional unlock window (`UnlockDuration`) only allows coming back; its expiry never interrupts use. While an app is in use, events from windows that are not activities (bubbles, keyboard) must not count as leaving. There is deliberately no debounce: the old one allowed a bypass by reopening the app within 2s.
3. `BlockDecisionEngine.decide()` holds all block/allow rules, including the never-block list; the order of its checks is documented in the KDoc. Device-specific protected apps (default dialer, launcher, keyboards) come from `ProtectedApps`.
4. On `Block`, the service starts `LockOverlayActivity`. Despite the name this is an Activity, not an overlay window. `SYSTEM_ALERT_WINDOW` is required because it exempts the app from Android 10+ Background Activity Launch limits, which otherwise drop `startActivity` silently.
5. On success, `LockOverlayViewModel` calls `repository.unlockApp()`. The service has no static instance and reads that state from the repository. This must happen before the lock screen closes, or the app's next window event blocks it again.

`PendingPermission` means the app is blocked but a permission is missing: the service does not open the lock screen and `MainViewModel.protectionStatus` shows it in the UI. The app must never claim protection is active when it is not. Permissions alone do not prove it: `MonitorHealth` tracks whether a service is really running and reports periods in which Android had killed it.

Banking apps start a second activity seconds after opening and Android lets it cover the lock screen (`BAL_ALLOW_FOREGROUND`), so the lock must be reopened. `resumeWhilePausing` on `LockOverlayActivity` matters here: without it Android waits 500 ms for the busy bank to pause. Keep the lock screen's typed input when the same package is locked again.

Going to Recents straight from the lock screen shows an extra Veto card even with `excludeFromRecents`. Finishing the lock activity when the launcher resumes (at once or 1 s later) does not remove it on the Moto G17 launcher; do not retry that.

There are two detection services, never both active: `AppMonitorService` (accessibility events) and `UsageMonitorService` (optional; polls `UsageStatsManager` while the screen is on, through `ForegroundTracker`, at the pace set by `PollPacer`: 400 ms, or 100 ms for 10 s after locking). `BlockHost` holds everything they share, including `BlockEnvironment`. `VetoApplication.syncUsageMonitor()` derives which one should run from the granted permissions; there is no saved "mode". Accessibility wins when both are granted.

Returning to an app from Recents may log no `ACTIVITY_RESUMED`: Android keeps it active behind the launcher (never paused) for a while. `ForegroundTracker` infers the return from the launcher pausing with the app still active, and waits one short poll so that opening a different app is not mistaken for it.

The system rebinds the accessibility service after boot; `StartMonitorReceiver` exists only for `UsageMonitorService`; it also runs a non-waking alarm every 5 min, because after a low-memory kill Android once took 10 h to restart the service. That service can start and open the lock screen from the background because of `SYSTEM_ALERT_WINDOW`; with `targetSdk` 35+ the service start would also need a visible overlay window or another exemption. `PackageChangeReceiver` is registered by the services, since Android 8+ does not deliver that broadcast to manifest receivers.

### Persistence

`VetoRepository` stores everything in SharedPreferences: one JSON blob under `app_data` plus `unlocked_windows`.

- Use the single `VetoApplication.repository`. Each write re-reads, modifies and commits under a process-wide lock, then updates the `StateFlow`s before returning. There is no preference listener.
- Writes throw `IOException` when the commit fails; ViewModels must catch it and show an error.
- Change the lock with `updateLockConfig { it.copy(...) }`, not `saveLockConfig` with a stale snapshot.
- A new `LockConfig` field must also be added to the private `AppData` class and both of its mapping functions, or it is silently not persisted.
- Unreadable data is copied to `app_data_corrompido` and exposed through `dataCorrupted`.
- Compare unlock windows and lockouts against `VetoApplication.clock` (`TrustedClock`), never `System.currentTimeMillis()`, or changing the device clock bypasses them.

### UI

There is no DI framework: ViewModels are built by hand-written factories in `MainActivity.kt` and `LockOverlayActivity.kt`. Pass them the application context, never the Activity. System permissions are re-read on resume, as Android does not notify the app when they change.

`MainActivity` relocks when it stops. Settings actions that weaken protection ask for the current credential again (`ProtectedAction` in `SettingsScreen.kt`).

`UnlockViewModel` is the shared base of both lock screens (`PinGateViewModel`, `LockOverlayViewModel`); the progressive lockout is in `LockoutPolicy`. `PinPad` reports an edit function instead of the new value, because building on the last drawn value lost digits on fast taps.

During setup, `PermissionChecker.changes()` reports grants while Veto is in the background, and `returnToApp()` brings it back. Android only allows that background start once the accessibility service has connected, hence `VetoApplication.serviceConnected`. `MainActivity` is `singleTask` so this never creates a second instance.

Setup saves only the step name. The credential is written together with the apps by `completeSetup` at the end, so resuming must never land after credential creation.

### Banking apps

Some banking apps refuse to run while any accessibility service is enabled (confirmed by the user with Itaú). Veto must not try to hide from them. `UsageMonitorService` is the supported answer: accessibility is really off. Do not toggle accessibility when a bank opens: `disableSelf()` exists, but re-enabling needs `WRITE_SECURE_SETTINGS`, so every app would be left unprotected. Keep the footprint small: no window content, no `QUERY_ALL_PACKAGES`, and no `isAccessibilityTool` claim.

### Testing seams

- `uiautomator dump` disconnects and reconnects the accessibility service, so events around a dump are not representative.
- Fakes shared by JVM and instrumented tests are in `app/src/sharedTest`. Screen tests extend `ScreenTest` (real screens and repository over in-memory preferences); `ActivityFlowTest` uses the real app data and skips itself outside an emulator.
- `VetoRepository(context, injectedPrefs, timeSource, ioDispatcher)` takes a `FakeSharedPreferences`; set `failCommits` to simulate disk failures.
- ViewModels take a `PermissionChecker`, `InstalledAppsSource` and dispatchers.
- With a frozen `TestTimeSource` the lockout countdown never ends, so tests must cancel `lockoutJob`.
- `FLAG_SECURE` makes screenshots black; `uiautomator dump` still works.

`AUDIT_AND_FIX_PLAN.md` is a historical bug audit. Its checkboxes are all unticked, but many of the fixes are already in the code; verify against the source before acting on it. `AUDITORIA.md` is the current audit, with the status of each finding.
