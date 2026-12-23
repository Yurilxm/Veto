# Veto App - Bug Audit and Fix Plan

## Root Cause Analysis

### 1. Crash after enabling Accessibility
**Root Cause:** In `AppMonitorService.kt`, the `startForegroundService()` method creates a notification channel on Android 8+ but the channel creation is inside a try-catch. However, if `startForeground()` fails for any reason (e.g., foreground service type not supported), the service continues but `isServiceReady` is still set to `true`. The real crash was likely:
- `IllegalArgumentException` from `startForeground()` with invalid channel ID
- `SecurityException` if foreground service permission not granted
- Race condition in `onServiceConnected()` where StateFlow collection happens on wrong lifecycle

**Files affected:**
- `app/src/main/java/com/veto/app/service/AppMonitorService.kt`

### 2. Icons not showing in onboarding (Select Apps screen)
**Root Cause:** In `SetupScreen.kt`, the `SelectAppsScreen` composable uses `produceState` to load apps with icons on IO dispatcher. However, the icons are loaded using `loadAppIcon` which creates new `ImageBitmap` objects. The problem is:
- `produceState` initial value is `emptyList()` - UI renders empty first
- Icons are loaded asynchronously but the `LaunchableApp` data class holds the icon
- The list is replaced entirely when loading completes, causing recomposition
- Main screen uses `MainViewModel.loadApps()` which loads icons in ViewModel init and holds them in `_apps` StateFlow

**Files affected:**
- `app/src/main/java/com/veto/app/ui/SetupScreen.kt`
- `app/src/main/java/com/veto/app/ui/MainViewModel.kt`

### 3. Search bug - no clear button, wrong filtering
**Root Cause:** In `MainScreen.kt`, the search field has a trailing icon (clear button) that only appears when `searchQuery.isNotEmpty()`. However:
- The filter in `MainViewModel.filteredApps` uses `app.label.lowercase().contains(query.lowercase())` - this doesn't handle accents (diacritics)
- No debounce on search query - every keystroke triggers recomposition
- The filter searches only in label, not package name
- When query is "ins", "Instagram" should match but may not due to case/accent issues

**Files affected:**
- `app/src/main/java/com/veto/app/ui/MainViewModel.kt`
- `app/src/main/java/com/veto/app/ui/MainScreen.kt`

### 4. Blocking not working reliably / permission flow confusing
**Root Cause:** Multiple issues:
- `BlockDecisionEngine` correctly returns `PendingPermission` when permissions missing, but `AppMonitorService` still tries to show lock screen
- The permission checker in `MainActivity` checks for exact string match "com.veto.app.service.AppMonitorService" in enabled services - may not match if fully qualified name differs
- Onboarding doesn't clearly explain WHY each permission is needed in one sentence
- No queryAllPackages in manifest for Android 11+ (already present but needs verification)

**Files affected:**
- `app/src/main/java/com/veto/app/domain/BlockDecisionEngine.kt`
- `app/src/main/java/com/veto/app/service/AppMonitorService.kt`
- `app/src/main/java/com/veto/app/ui/SetupScreen.kt` (PermissionsScreen)
- `app/src/main/java/com/veto/app/ui/MainActivity.kt`

---

## Fixes to Implement

### Fix 1: Crash after enabling Accessibility
- [ ] Make `startForegroundService()` more robust with proper error handling
- [ ] Add proper foreground service type handling for different API levels
- [ ] Ensure `isServiceReady` is only set after successful startForeground
- [ ] Add null-safety for `AppMonitorService.instance` access

### Fix 2: Icons in onboarding
- [ ] Move icon loading to ViewModel (like MainViewModel) instead of composable
- [ ] Cache icons in memory (LruCache) to avoid reloading
- [ ] Use same icon loading logic in both SetupViewModel and MainViewModel
- [ ] Show placeholder while loading, not empty list

### Fix 3: Search improvements
- [ ] Add diacritic-insensitive search (normalize both query and label)
- [ ] Search in both label AND package name
- [ ] Add debounce (300ms) to search query
- [ ] Ensure clear button (X) appears immediately when typing
- [ ] Fix "empty list" vs "no results" distinction

### Fix 4: Blocking reliability & permission flow
- [ ] In `AppMonitorService`, don't attempt to show lock screen if `PendingPermission` - just log
- [ ] Improve permission checker to use `PackageManager` for accessibility service check
- [ ] Update PermissionsScreen with clear 1-sentence explanations
- [ ] Add direct deep links to each permission settings
- [ ] Verify QUERY_ALL_PACKAGES works for app listing

---

## Tests to Add/Update

### Unit Tests (JVM - `:app:testDebugUnitTest`)
- [ ] `SearchFilterTest` - case insensitive, diacritics, substring in label/package, clearQuery, empty vs no-match
- [ ] `IconLoadingTest` - icon caching, placeholder handling, memory management
- [ ] `BlockDecisionEngineTest` - all decision paths including PendingPermission
- [ ] `VetoRepositoryTest` - StateFlow reactivity, invalid states, rapid toggles
- [ ] `SecurityUtilsTest` - existing + edge cases

### Instrumentation Tests (androidTest - device/emulator)
- [ ] `AppMonitorServiceTest` - service lifecycle, onServiceConnected, onInterrupt
- [ ] `PermissionFlowTest` - accessibility/overlay permission checks
- [ ] `OnboardingFlowTest` - full setup flow with permissions

---

## Quick Test Commands

```bash
# Unit tests (fast, JVM only)
./gradlew :app:testDebugUnitTest

# Specific test class
./gradlew :app:testDebugUnitTest --tests "com.veto.app.BlockDecisionEngineTest"

# Instrumentation tests (requires device/emulator)
./gradlew :app:connectedAndroidTest

# Capture logcat for crash debugging
adb logcat -s VetoAppMonitor VetoBootReceiver VetoPackageReceiver VetoDeviceAdmin *:E

# Build release APK (tests R8/shrinkResources)
./gradlew :app:assembleRelease
```

---

## Validation Checklist (on real device)

1. **Crash test**: Enable accessibility → open app → no "keeps stopping"
2. **Icons test**: Fresh install → onboarding Select Apps screen → icons visible immediately
3. **Search test**: Type "ins" → Instagram appears → X button visible → tap X clears query
4. **Blocking test**: Block Instagram + Telegram → open them → lock screen appears → unlock works
5. **Permission flow**: Fresh install → onboarding explains each permission in 1 sentence → direct shortcuts work
6. **No false positive**: Disable accessibility → main screen shows "Pendente" not "Ativo"