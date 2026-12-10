# AdaptIQ responsive UI and gaming completion update

## Source baseline

This update was prepared from the uploaded `AdaptIQ_GitHub latest(1).zip` source tree (Git HEAD `5db6888`). The existing `app` and `admin` Android modules, package IDs, backend, data layer, recording service, and research activities have been retained.

## UI changes

- Shared `AdaptIQSectionHeader` now stacks the heading, subtitle, and optional status badge vertically. A status badge can no longer squeeze a heading into a narrow side-by-side column.
- Shared `AdaptIQStatusBadge` text is single-line and does not wrap character-by-character.
- Shared participant screen containers now respect safe drawing insets; the scrollable container also responds to the IME/keyboard.
- Dashboard action cards place the ACTIVE status below the title rather than beside it.
- Research session metadata and each activity status are stacked to avoid narrow badge columns.
- Study progress text is stacked rather than forced into a single row.
- Cloud-sync status and previous-session status badges are placed below their descriptive text.
- Runner and driving selection cards place their labels/statuses below the game titles.
- Driving-game practice, pause, and results overlays use responsive width constraints instead of fixed 380/440/480 dp widths.
- Researcher login server presets are full-width vertical chips, including USB Proxy; connection status is stacked below the test button.
- Admin dashboard and session-history headers stack controls on narrow displays. Admin content screens respect safe drawing insets.

## Gaming completion logic

- Runner and Driving completion are recorded independently, keyed by the current `sessionId` in SharedPreferences.
- Practice results return to game selection and do not mark a research game complete.
- An official Runner trial marks only Runner complete; Activity 13 remains in progress until Driving is also completed.
- An official Driving trial marks only Driving complete; Activity 13 remains in progress until Runner is also completed.
- Activity 13 is marked complete only after both session-specific flags are true.
- Replaying a game does not re-run the overall completion transition after both games have already been recorded.
- Game selection displays separate completion badges for Runner and Driving.

## Scope and limitations

- The app's existing session lifecycle does not currently restore an active `sessionId` after the Android process is killed. The new completion flags are persisted by session ID and are retained while returning to/reopening the Gaming screen during the active app session. Full process-death session restoration is not claimed by this patch.
- The researcher login/authentication workflow and the two launcher applications have been preserved. `app` remains the participant app (`com.example.adaptiq`); `admin` remains the researcher/admin app (`com.example.adaptiq.admin`). Two launcher icons are expected because the source project intentionally builds two applications.
- Backend URL reachability is not changed by this UI patch. A phone cannot reach a laptop's LAN address unless the backend is running, the phone and laptop can communicate over the network, and firewall rules permit the backend port.

## Verification performed

- Confirmed the project still contains both original Android modules and their original application IDs.
- Checked edited Kotlin files for balanced delimiters.
- Ran the Kotlin compiler parser over the edited Kotlin source files; no parser/syntax diagnostics were found. Type resolution was not verified because Android/Compose dependencies were not available to the standalone compiler.
- Gradle build was attempted with the project's Gradle 9.6.0 wrapper. It could not start because this environment could not resolve `services.gradle.org` (`UnknownHostException`). Therefore Kotlin/Android compilation, unit tests, APK installation, and physical-device rendering remain unverified.

## Android Studio setup

Open the extracted `AdaptIQ_GitHub` project root (the folder containing `settings.gradle.kts`). Android Studio will create a machine-specific `local.properties` file during Gradle sync. Do not copy another computer's `local.properties` into this project.
