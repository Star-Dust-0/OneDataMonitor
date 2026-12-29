# Changelogs

All notable changes to OneDataMonitor will be documented in this file.


## v1.5.0

### First-Time Setup Wizard Cleanup & One UI 8 Parity
- **Removed External Site Links from First-Time Setup (`SetupActivity` & `fragment_disable_battery_optimisation.xml`)**:
  - Removed the `"Extra optimisation tips"` external browser row (`dontkillmyapp.com`), the OEM skin warning banner, and hidden `android.os.SystemProperties` reflection.
  - Upgraded the Battery Optimisation step to native One UI 8 `RoundedLinearLayout` + `CardItemView` rows (`io.github.tribalfs:oneui-design`).
- **Fixed Setup Bugs & Layout Overlap**:
  - Fixed Android 10–16 permission routing bug in `SetupActivity` where revoking Usage Access routed to `READ_PHONE_STATE` instead of Usage Access.
  - Removed premature `onResume()` call inside `RequestUsagePermissionFragment.onCreate()`, fixed `setup_fragment_host` overlapping `setup_progress`, switched `setup_progress` to native SESL8 horizontal `SeslProgressBar`, removed duplicate system-bar insets, and upgraded secondary setup actions to native One UI buttons.

### All 8 One UI Widgets & Widget Customization Overhaul
- **Pixel-Aligned `WidgetCustomizationActivity`**:
  - Unified horizontal card alignment (`10dp` margins across preview stage, radio groups, color cards, and footer), switched cards to `RoundedLinearLayout`, restored `26dp` One UI pill radius on Reset/Apply buttons, and removed double system-bar insets.
  - Enabled full `0%–100%` opacity range (default `80%`), hid unused Wi-Fi accent picker on `4×1` bar widgets (in addition to `2×1`), kept tap-action and refresh-interval edits in draft state until **Apply** (and reset them on **Reset**), and offloaded `NetworkStatsManager` preview/apply work to `AppExecutors.io()`.
- **Dynamic Contrast, Resizing & Accuracy Across All 8 Widgets (`OneUiWidgetHelper` & `OneUiWidgetProvider`)**:
  - Added alpha-blended background luminance detection (`isEffectiveBackgroundLight`) and dynamically tinted all primary/secondary labels, stadium tracks, and dividers so custom light/dark/translucent widget backgrounds remain legible in both Light and Dark themes.
  - Fixed `2×2` Data Plan Bar stale title (`Data usage · <cycle>`), balanced `4×1` Data Plan Bar symmetry with a Wi-Fi sub-label, normalized `4×2` squircle padding to `16dp`, localized hardcoded `"Mobile"` strings, added `onAppWidgetOptionsChanged` for live launcher resize re-rendering, and fixed monthly days-left calculation across variable month lengths.

### Performance, RecyclerView Recycling & Security Hardening
- **Restored 100% ViewHolder Recycling & Eliminated LiveData Observer Leaks**:
  - Removed `getItemViewType(position) { return position; }` and per-bind `LiveData.observe(...)` leaks from `AppsListAdapter` and `DiagnosticsHistoryAdapter` (plus `TranslatorAdapter`), added proper stable `getItemId(position)` implementations, shared `AppDataUsageAdapter`'s bounded `LruCache` for async app icon loading in `AppsListAdapter`, fixed recycled row visibility in `OSSLicenseAdapter`, and fixed 4× redundant layout inflation + empty-list divide-by-zero in `DonorAdapter`.
- **Fixed `ContainerActivity`, `AppPickerActivity` & `AppDataLimitFragment` Bugs**:
  - Eliminated exponential `LiveData` observer multiplication in `ContainerActivity`, offloaded `AppPickerActivity` SQLite/PackageManager loading to `AppExecutors.io()` (fixing the fresh-install infinite loading skeleton and removing `static Intent`), and fixed a `NullPointerException` in `AppDataLimitFragment` when tapping OK before picking an app.
- **Zero Raw Threads in `AppUpdater` & Security Hardening**:
  - Migrated `AppUpdater.kt` disk cleanup and network tasks from raw threads to `AppExecutors.io()` and scoped `github.com` APK download URLs strictly to `/Star-Dust-0/OneDataMonitor/releases/download/`.
  - Removed unused `SYSTEM_ALERT_WINDOW` and `READ_PRIVILEGED_PHONE_STATE` permissions from `AndroidManifest.xml`, restricted `FileProvider` (`provider_paths.xml`) from root `<external-path path="."/>` to app-private `logs/` and `updates/`, hardened `CrashReporter` (`ApplicationContext` + crash-loop protection), and eliminated all remaining `CardView` usages.


## v1.4.0

### One UI 8 Update Screen & Visual Parity
- **Redesigned App Updates Screen (`activity_updates.xml` & `UpdatesActivity.kt`)**:
  - Replaced the custom 12dp `progressDrawable` override with Samsung SESL8's native horizontal `SeslProgressBar` with smooth animated progress (`setProgress(percent, true)`), indeterminate sweep support when total size is unknown, and a dedicated One UI 8 percent/MB caption row.
  - Enabled One UI 8 collapsible large header (`app:expandable="true"`), migrated cards to `RoundedLinearLayout`, upgraded the GitHub Releases row to `CardItemView` with native divider/inset, upgraded Cancel to `OneUiTextButton`, and standardized `sec` typography.
- **Flat One UI 8 Polish**: Removed legacy `CardView` wrappers and residual elevation from `fragment_about.xml`, `app_license.xml`, and `fragment_welcome.xml`.

### Stability, ANR Prevention & Main-Thread Smoothness (P0/P1)
- **Async Widget Updates (`goAsync()`)**: Offloaded `WidgetRefreshReceiver.onReceive` and `OneUiWidgetProvider.onUpdate` `NetworkStatsManager` queries to `AppExecutors.io()`.
- **60/120fps Scrolling in Usage & Limit Lists**:
  - Added `LruCache<String, Drawable>` + background icon loading in `AppDataUsageAdapter` (evicted on `onTrimMemory(TRIM_MEMORY_UI_HIDDEN)`), and fixed a `!=` string reference comparison bug on the tethering package check.
  - Offloaded `getAppMobileDataUsage` in `AppDataLimitAdapter.onBindViewHolder` to `AppExecutors.io()` with caching and a divide-by-zero guard.
- **Zero Main-Thread Startup DB/Stats Blocking**: Added fast `O(1)` `DatabaseHandler.hasUsageData()` offloaded in `MainActivity.onCreate()`, and offloaded `HomeFragment.updateDataBalance()` `NetworkStatsManager` queries to `AppExecutors.io()`.
- **Android 14–16 Receiver Safety**: Standardized all 5 dynamic `registerReceiver` calls to `ContextCompat.registerReceiver(..., ContextCompat.RECEIVER_NOT_EXPORTED)`.
- **Lifecycle-Safe Delayed Callbacks & Threads**: Replaced leaky `new Handler().postDelayed(...)` calls in `AppDataLimitFragment` and `DataPlanFragment` with view-bound `postDelayed` + `isAdded()` guards, and replaced the raw `new Thread(...)` in `NetworkDiagnosticsFragment` with `AppExecutors.io()` + empty-latency guard.

### Resource & APK Size Optimization (P2)
- **Unified Background Executors**: Replaced 4 separate `Executors.newSingleThreadExecutor()` pools (`NotificationService`, `DataUsageMonitor`, `AppDataUsageMonitor`, `DailyQuotaAlertReceiver`) with shared `AppExecutors.io()`, and replaced static `DataUsageMonitor` Service reference with `WeakReference`.
- **WebP Asset Compression**: Converted 5 large setup PNGs (`1.70 MB` → `201 KB`), saving **~1.5 MB** in APK size and reducing setup RAM footprint.


## v1.3.0

### Battery, RAM & SystemUI Stability (P0)
- **Fixed `RemoteViews` Action Accumulation Leak**: Removed static `contentView` / `bigContentView` in `CompoundNotification` and instantiated fresh `RemoteViews` only when an update is actually posted, preventing unbounded `RemoteViews.mActions` growth over long uptime.
- **Idle Suppression for 1-Second Notification Loops**: Added full state change-detection in `LiveNetworkMonitor` and `CompoundNotification` so identical ticks (e.g., idle `0 KB/s`) skip `postNotification(...)` and `setWhen(...)` completely, slashing SystemUI IPCs and battery wakeups.
- **Eliminated Static Service/Builder Leaks & Hardened Loops**: Removed static `Service`/`Builder`/`ConnectivityManager` references (using `WeakReference` for receiver callbacks), ensured full cleanup in `onDestroy()`, and wrapped periodic ticks in `try/catch (Throwable)`.

### CPU, GC & Threading Efficiency (P1)
- **Background Thread Priority & Core Timeout**: Configured `AppExecutors` with `Process.THREAD_PRIORITY_BACKGROUND` and `allowCoreThreadTimeOut(true)` so background work stays on efficiency cores and idle threads wind down automatically.
- **Zero Per-Second `SharedPreferences` Lookups & Primitive Byte Math**: Replaced `Long`/`Float` autoboxing with primitive `long`/`float` and cached hot-path preferences in `volatile` fields updated via `OnSharedPreferenceChangeListener`.
- **Optimized `StatusBarIconRenderer`**: Hoisted `BOLD_SANS` `Typeface`, reused `Paint` via `ThreadLocal`, replaced regex `split("\\s+")` with `indexOf(' ')` parsing, and bounded `LruCache` to 32 entries.
- **Removed Unnecessary `PackageManager.GET_META_DATA` Flags**: Switched `getInstalledApplications(PackageManager.GET_META_DATA)` to `getInstalledApplications(0)` in `MainActivity`, `AppPickerActivity`, and `AppDataLimitFragment`.

### SQLite Singleton, Final `AsyncTask` Removal & Dependency Cleanup (P2)
- **Singleton `DatabaseHandler`**: Added `DatabaseHandler.getInstance(Context)` backed by `ApplicationContext` and migrated all call sites to share a single `SQLiteOpenHelper` instance.
- **100% `AsyncTask`-Free Codebase**: Migrated the last remaining `AsyncTask` subclasses (`ValidateURL` in `DiagnosticsSettingsFragment` and `SpeedTest` in `NetworkDiagnosticsFragment`) to `AppExecutors` with lifecycle/cancellation safety, and removed all remaining `AsyncTask` imports.
- **Pruned Obsolete Dependencies**: Removed unused `androidx.legacy:legacy-support-v4` and `androidx.lifecycle:lifecycle-extensions` from `app/build.gradle`.


## v1.2.1

### Memory Leaks, Database & Dynamic Status-Bar Icons
- **Eliminated Static View/Context/Activity Leaks**: Converted static UI references in `AppDataUsageFragment`, `HomeFragment`, `SystemDataUsageFragment`, `AppDataLimitFragment`, `NetworkDiagnosticsFragment`, `DonateFragment`, and `SetupFragment` to lifecycle-cleared instance fields (`WeakReference` for active fragment callbacks).
- **Database Cursor & SQLite Leak Fixes**: Wrapped all `SQLiteDatabase` and `Cursor` operations in `DatabaseHandler` with `try-with-resources`.
- **Dynamic Canvas Status-Bar Icons**: Added `StatusBarIconRenderer` (`Canvas` + `Bitmap` + `IconCompat.createWithBitmap` + `LruCache`) and removed **1,383** static `ic_signal_*` and `ic_data_usage_percent_*` drawable XMLs (zero `Resources.getIdentifier()` lookups, smaller APK).

### Native Android APIs
- **Shared `AppExecutors`**: Replaced deprecated `java.util.Timer` / `TimerTask` in `LiveNetworkMonitor` and `CompoundNotification` with `ScheduledExecutorService` (`ScheduledFuture`), and replaced `AsyncTask` in `MainActivity`, `HomeFragment`, `SystemDataUsageFragment`, `AppDataUsageAdapter`, `AppPickerActivity`, and `AppDataLimitFragment` (also fixing an $O(N^2 \log N)$ sort-in-loop bug and cutting redundant `NetworkStats` IPCs in `MainActivity.LoadData` by 66%).
- **Removed `ActivityManager.getRunningServices`**: Replaced all 4 deprecated service-enumeration loops in `Common` with `volatile boolean isServiceRunning` flags.
- **Predictive Back (`OnBackPressedDispatcher`)**: Replaced deprecated `onBackPressed()` calls and overrides in `AppPickerActivity`, `CrashReportActivity`, and `SetupActivity`.

### One UI 8 Components & Manifest Security
- **Remaining `SeslProgressBar` & `SwitchItemView`**: Upgraded the 4 remaining horizontal `ProgressBar` views (`activity_setup`, `activity_updates`, `app_data_usage_item`, `fragment_home`) to `androidx.appcompat.widget.SeslProgressBar`, and replaced the `SwitchCompat` row in `activity_updates` with `dev.oneuiproject.oneui.widget.SwitchItemView`.
- **Hardened `AndroidManifest.xml`**: Set `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, `android:exported="false"` on all internal services, receivers, and `CrashReportActivity`, and removed dead manifest `SCREEN_ON`/`SCREEN_OFF`/`USER_PRESENT` intent filters.


## v1.2.0

### Native Android APIs, Performance & Battery Optimization
- **Leak-Free Batched `NetworkStatsManager` Queries**:
  - Closed every `NetworkStats` cursor in `try/finally` blocks across `NetworkStatsHelper` to eliminate native Binder/FD leaks.
  - Replaced `do/while` empty-iterator bugs and per-bucket allocations with safe `while (hasNextBucket())` loops reusing a single `NetworkStats.Bucket`.
  - Eliminated N+1 full-device IPC storms for excluded apps and monitored app limits by batching UID lookups into single-pass `querySummary` calls (`sumUsageForUids` & `getAppsMobileDataUsageMap`).
  - Fixed month-boundary calculation in weekly `updateOverview` using native `Calendar` arithmetic.
- **Battery-Friendly Background Monitoring**:
  - Moved `NotificationService`, `DataUsageMonitor`, `AppDataUsageMonitor`, and `DailyQuotaAlertReceiver` checks off the main thread onto dedicated background `ExecutorService`s via `goAsync()`.
  - Replaced aggressive 30s–60s `AlarmManager.setExactAndAllowWhileIdle` / `RTC_WAKEUP` polling with screen-aware (`PowerManager.isInteractive()`), network-aware (`ConnectivityManager.NetworkCapabilities`), non-wakeup `AlarmManager.setWindow` scheduling — zero background CPU wakeups while the screen is off, resuming immediately on `ACTION_SCREEN_ON`.
  - Replaced deprecated `NetworkInfo` / `getActiveNetworkInfo()` in `NetworkDiagnosticsFragment` with native `ConnectivityManager.getActiveNetwork()` + `NetworkCapabilities`.
  - Fixed `Common.refreshService()` to start foreground services via `ContextCompat.startForegroundService()` on Android 8+.
- **Bug & Leak Fixes**:
  - Fixed Android 12+ speed-spike bug in `LiveNetworkMonitor` and `CompoundNotification` where `updateInitialData()` added onto previous `TrafficStats` counters instead of resetting to 0.
  - Fixed `LiveNetworkMonitor` & `CompoundNotification` service leaks in `onDestroy()`, infinite recursion when `ConnectivityManager` is null, background-thread `SemToast` crash, and `autoHide` visibility restore.
  - Cached speed & percentage drawable resource IDs in `ConcurrentHashMap` instead of running `Resources.getIdentifier()` reflection lookups every second.
  - Replaced locale-fragile string parsing of formatted data usage with direct raw-byte comparisons in `NotificationService`, `CompoundNotification`, `DataUsageMonitor`, and `AppDataUsageMonitor`.

### One UI 8 Design & Animation Fidelity (`tribalfs/oneui-design`)
- **Native One UI 8 Elastic Overscroll Physics**: Removed global `android:overScrollMode="never"` from light and dark themes so Samsung One UI 8's native stretch/bounce overscroll animations work across all lists and scroll views.
- **Native One UI 8 Spinners (`SeslProgressBar`)**: Replaced all remaining stock Android circular `ProgressBar` spinners (`fragment_app_data_limit`, `activity_updates`, `layout_apps`, `fragment_network_diagnostics`, `process_dialog`) with Samsung's `androidx.appcompat.widget.SeslProgressBar`.
- **Flat One UI 8 Pill Buttons & Cards**: Removed Material3 press elevation (`stateListAnimator="@null"`, `elevation="0dp"`), added bold `sec` typography and One UI touch ripple on `OneUiButton` / `MaterialButton` / `OneUiTextButton`, migrated `Theme.License` to `Theme.DataMonitor`, and removed residual card elevations.
- **Dependency Cleanup**: Removed unused `CircularProgressIndicator` dependency.


## v1.1.5

### Widget Settings Crash Fix
- **Fixed crash opening widget settings**: the real preview inflated the widget's RemoteViews with the activity context, so AppCompat swapped ImageView for AppCompatImageView and `RemoteViews.apply` threw `ActionException` on `setImageBitmap`. The preview now inflates with the application context — the same way the launcher inflates the widget — so it renders and matches the home screen.
- **Crash report from the home screen**: `WidgetCustomizationActivity` now installs the crash reporter itself, so a crash there shows the report screen even when it is the first activity in the process.


## v1.1.4

### Real Widget Preview, Per-Widget Refresh & Legacy Cleanup
- **Real Live Preview**: The preview in Widget style & colors is now the widget itself — the same RemoteViews the provider pushes to the home screen, inflated at that widget's actual size with the real usage snapshot and the colours being chosen.
- **Actions Card Corners**: The selected radio row's highlight is clipped to the card's rounded corners (`clipToOutline`), matching the Data Plan radio card.
- **Per-Widget Refresh Interval**: Refresh interval moved into each widget's own settings (1/2/5/10/15 minutes, inheriting the old Setup value until changed).
- **Legacy Setup Widget Section Removed**: Removed dead legacy Setup widget controls and moved "Refresh widget" into the top Setup card.
- **Widget Dot Colours**: Mobile/Wi-Fi dots now take the colours chosen in settings.


## v1.1.3

### Widget Configuration & Screen Alignment Fixes
- **Per-Widget Configuration & Preview**: `WidgetCustomizationActivity` now detects the exact widget being configured (`appWidgetId`) — Numbers widgets show a Numbers-only preview and "Mobile dot color" (no progress bar), and 2×1 Bar widgets hide Wi-Fi color options.
- **80% Default Widget Opacity**: Changed default background opacity from 60% to 80% across `OneUiWidgetHelper` and `WidgetCustomizationActivity` (including Reset).
- **Actions Radio Rows**: Removed the redundant double-nested card around `RadioItemViewGroup` in widget configuration so the One UI radio bullets and divider align cleanly.
- **Dialog Title Padding**: Preserved `24dp` One UI horizontal padding in `OneUiSheet` so dialog titles (e.g., *Data warning trigger level*) never hug the left border.
- **Exclude Apps Empty State**: Centered the empty state (`No apps added yet`) with One UI's `84dp` accent circle instead of pinning it to the bottom-left corner.
- **App Picker Search Overlap**: Fixed `activity_app_picker.xml` constraints so the app list starts cleanly below the `Find an app` search box instead of overlapping the first item.


## v1.1.2

### Fixes & One UI Refinements
- **One UI 8 Floating Pill Bar**: Replaced the inverted grey/dark rectangular toggle drawable with exact One UI 8 full-pill (`999dp`) floating bar surface, inset translucent pill selection indicator, and matching pill touch ripple.
- **Weekly Chart Top Cap**: Subtracted column padding and added top headroom in `HomeFragment.setChartBar` and `layout_overview.xml` so `2 GB+` bars keep their full rounded pill cap and never clip flat at the top.
- **Network Diagnostics UI & Engine**:
  - Fixed the `diagnosticsInfo` notice overlapping the speedometer gauge during tests (cleanly hides instead of translating upward onto the gauge).
  - Replaced the broken legacy `SpeedTestSocket` + dead `otenet.gr`/`azurespeed.com` defaults with a reliable OkHttp3 HTTPS streaming engine backed by Cloudflare global speedtest endpoints (`speed.cloudflare.com`), with live Mbit/s gauge updates and proper error recovery.


## v1.1.1

### One UI Polish & Fixes
- **2×2 Numbers Widget**: Aligned edge padding to the standard `18dp` One UI widget inset (matching the 2×2 Bar widget).
- **Floating Pill Bottom Bar**: Switched to a genuine One UI 8 floating pill bar (`OneUiFloatingNavBar`) using `tribalfs/oneui-design`'s floating bar surface, pill touch ripple, and `SINE_IN_OUT_90` sliding selection pill — zero square-vs-oval ripple conflict and clean footer spacing.
- **Weekly Overview Chart**: Redesigned to Samsung One UI Device Care style — alternating vertical column strips, right-aligned Y-axis labels, flat solid One UI blue/green pill bars, and a circular highlight badge on today's day.
- **Overflow Icon**: Fixed the 3-dot (`⋮`) toolbar overflow icon to render white in dark mode and dark in light mode (`@color/text_primary`) instead of blue.


## v1.1.0

OneDataMonitor v1.1.0 — genuine `tribalfs/oneui-design` + SESL8 UI rebuild & fixes.

### One UI Design & Animations
- Replaced custom overflow `PopupWindow` with native SESL `ToolbarLayout` overflow menu (`SeslMenuPopupWindow`) with genuine One UI corners, ripple, and enter/exit animations.
- Replaced custom `OneUiNavBar` with native SESL `BottomNavigationView` placed in `ToolbarLayout`'s `footer` slot — fixes the square-vs-oval press/selection mismatch and prevents content from being cut off behind the bottom bar.
- Restored native `ToolbarLayout` collapsible One UI header and animations on all top-level screens.
- Migrated Theme picker, confirmation dialogs (`OneUiConfirmSheet`), and custom sheets (`OneUiSheet`) to native SESL `AlertDialog` (`@style/OneUI.ThemeOverlay.AlertDialog`) with proper One UI borders, padding, dividers, and animations.

### Widgets & Cleanup
- Updated 2x2 Numbers widget to stack "Mobile" and "Wi-Fi" labels above their values (no more "Mob..." truncation or repeated "Today" line).
- Consolidated repository to `main` branch only and updated release workflow.


## v2.4.0

Data Monitor v2.4.0 release <br>
This release features multiple changes and improvements.

### What's new?
- Added support for Android 14.
- Introducing Smart data allocation and quota alert (Beta). Manage your data plan with a daily quota, data rollover and usage alert.
- Updated plan details view. The home screen now features the number of days remaining in your data plan.
- Added custom filter for app usage. Now you can take control over viewing app data usage for any specific time period.

### Fixes and Improvements
- Fixed app usage showing incorrect total data usage at times.
- Fixed notification issues on Android 14.
- Improved calculations related to data plan and its validity.
- Localisation fixes and improvements.
- Fixed certain crashes and improved exception handling.
- Added Malay and Hebrew translations.
- Other minor changes and improvements.


## v2.3.2

Data Monitor v2.3.2 release <br>
This release includes certain changes and improvements.

### What's new?
- Introducing Wall of Thanks, a dedicated space to acknowledge and express gratitude to our amazing supporters.
- Updated translations and added support for Japanese language.

### Fixes and Improvements
- Fixed the crash caused when app language was set to Traditional Chinese.
- Improved exception handling.
- Fixed the issue causing notifications to stop updating after a while.
- Fixed Live network speed count on some VPN connections.
- Resolved duplication of Live network speed notification.


## v2.3.1

Data Monitor v2.3.1 release <br>
This is a hotfix release with certain changes and bug fixes.

- Fixed a crash caused by a NullPointerException while starting and stopping the DataMonitor service.
- Fixed the invalid plan error when custom plan was not selected.
- Fixed multiple issues with network speed notification.
- Improved exception handling.
- Fixed certain timezone issues when adding a data plan.
- Other minor changes and improvements.


## v2.3.0

Data Monitor v2.3.0 release <br>
This release includes many changes and improvements.

### What's new?
- Added data plan auto-update. When enabled, custom data plan will automatically update itself with a similar one.
- Users can now change the time of their custom data plan.
- Home screen summary, shows the currently active plan, it's validity and the amount of data used and remaining.
- App details view now shows the total amount of data used by the app.
- Added a new session "Current Plan" to App usage filter, which shows the data usage during the span of the currently set data plan.
- Added a toggle to always show total data usage in notification irrespective of the slected options.
- Added support for Czech, Dutch, Marathi and Vietnamese languages.

### Fixes and Improvements
- Fixed multiple connection issues and crashes during Network diagnostics.
- Fixed issues with Data usage alert not working as intended.
- Fixed the crash caused due to the denial of SCHEDULE_EXACT_ALARM permission.
- Fixed ReceiverCallNotAllowedException while registering receiver.
- Fixed visibility issues with update check dialog.
- Fixed multiple instances of NumberFormatException caused due to decimal separator.
- Fixed combined notification text visibility in dark mode.
- Fixed widget refresh button tint in light mode.
- Fixed RuntimeException caused by the unavailability of drawable resources in API 23.
- Fixed error while instantiating LiveNetworkReceiver and CompoundNotificationReceiver.
- Fixed the crash caused due to a null list reference upon device reboot.
- Widget can now display mobile data usage without setting a data plan.
- Fixed incorrectly shown data plan reset notfication.
- Fixed an issue with app data usage where the previously selected data type was incorrectly shown after a refresh.
- Fixed the constant recreation of notification view when using cobined notification.
- Removed unused services.
- Updated network speed notification to remain on top of the tray when possible, based on priority level.
- Updated custom data plan validity check.
- Updated UI and dynamic color-scheme.
- Improved data usage calculation for better accuracy.
- Improved app responsiveness.
- Updated app dependencies.
- Other minor improvements and bug fixes.


## v2.2.0

Data Monitor v2.2.0 release <br>
This release includes many changes and improvements.

- Introducing Material You! A closer experience to your device with a new & revamped User Interface.
- Users can now add applications to the Excluded apps list, which will exclude their traffic from the data plan.
- The home screen now shows the amount of data left in the data plan.
- An all new custom data plan option. Now users can choose any start/end date.
- Added system language detection.
- Result of network diagnostics will now be saved to diagnostics history. Can be disabled from settings.
- Added the option to disable haptic feedback.
- Improved widget flexibility
- Added the option to combine Data usage and Network speed notifications into a single one.
- Added a toggle to enable or disable notifications on lockscreen.
- Updated the crash reporter for better crash logs.
- A new popup for weekly overview quick look.
- Now Mobile data/Wifi usage will not be included in total data usage in the notification if disabled in Setup.
- Added 3 additional options to notification refresh interval (1 sec, 15 sec, 30 sec) when combined notification is enabled.
- Fixed the crash caused by "," as the decimal seperator.
- Added support for Hindi, Bhojpuri, Korean, Indonesian and Uzbek languages.
- Updated app and gradle dependencies.
- Reduced the app download size.


## v2.1.0

Data Monitor v2.1.0 release <br>
This release includes many changes and improvements.

- Added custom data plan
- Added diagnostics server selection
- Added crash reporter
- Added speed meter to network diagnostics
- Updated user interface
- Added Material You themed app icon
- Added option to auto hide network indicator
- Data usage notifiaton now shows the percentage of data used as icon when a data plan is active
- App data usage now shows the total data used for the selected time period
- Added in-app battery optimisation checks
- Added option to hide wifi usage in widget
- Fixed crash due to NetworkCallback
- Fixed issue with navigation when going to app data usage from home
- Fixed duplicate list in app data usage
- Fixed weekly overview data not updating on refresh
- Fixed permission denied message before granting READ_PHONE_STATE permission
- Fixed crash while updating screen time
- Fixed monitor not starting on device boot
- Improved live network speed accuracy
- Updated app dependencies
- Added Russian, Turkish, German, Norwegian Bokmål, Portuguese, Spanish and Ukrainian translations


## v2.0.0

Data Monitor v2.0.0 release <br>
This major release includes many changes and improvements.

- Added live network speed monitor
- Redesigned Data Usage widget
- Added the ability to check for updates
- Revamped the user interface
- Added the ability to select monthly data reset date
- New date and time picker
- Added haptic feedback
- Added long press to view each day's data usage in weekly overview
- Fixed delay while opening app data usage stats view
- Updated network diagnostics connection method
- Updated mothly data usage calculation. If on a monthly data plan, monthly data usage will be calculated according to the reset date.
- Fixed not able to set Simplified Chinese as app language
- Added manual request for READ_PHONE_STATE permission on Android 9 and below
- Switched from Google OSS license plugin to internal OSS license View
- Added Telegram support group and Play store listing in about section
- Fixed error while refreshing App data usage
- Added new theme picker. Now app will follow system theme by default
- Added Simplified Chinese, Traditional Chinese, French, Arabic, Malayalam and Italian translations
- Minor code improvements and fixes


## v1.6.9

Data Monitor v1.6.9 release <br>

- Added Romanian Language
- Added Data usage in notification title
- Fixed system apps data usage stats not opening when app is opened from widget
- Fixed minor UI flaws


## v1.6.1

Data Monitor v1.6.1 release <br>

- Fixed crash while starting Data Usage receiver


## v1.6.0

Data Monitor v1.6.0 release <br>

- Added app usage time
- Minimal core changes


## v1.5.1

Data Monitor v1.5.1 hotfix release

- Fixed crash when using network diagnostics without network connection
- Optimized code

# v1.5

Data Monitor v1.5 release

- Added feature Network diagnostics
- Check Data speed and latency
- Fixed distorted icon shapes
- Fixed OEM battery settings in unsupported devices
- Updated some ui elements
- Bumped up targetSdkVersion to 31
- Updated app dependencies


## v1.0

Data Monitor v1.0

- Initial release
