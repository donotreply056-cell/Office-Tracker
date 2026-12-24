# OfficeTrack Agent Instructions

## Required context

- Read `planning.md` completely before changing the repository.
- Treat `planning.md` as the master implementation plan.
- Keep this file as the project-wide source of truth.
- Do not implement features from later phases unless the user explicitly
  approves them.

## Current project status

Android phases 0-5 are implemented; Phase 5 physical-device validation remains
pending. The user explicitly authorized implementing the Phase 9 FastAPI
backend before Android phases 6-8 and Phase 10 admin portal implementation.
The user has now authorized continuing Android work; Phase 6 synchronization
is implemented and Android unit/emulator tests pass. Live authenticated API
sync validation is pending.
Android phases 7-8 and Phase 11 deployment and release remain deferred.

## Repository rules

- Preserve existing working code and unrelated user changes.
- Make surgical changes and avoid broad rewrites.
- Use one repository for Android, backend, admin and deployment work.
- Keep `deployment/` reserved for Phase 11; do not add empty implementation
  modules.
- Keep admin portal work within the user-approved Phase 10 scope. Add backend
  endpoints only when directly required by the admin interface.
- Create Android modules only when a concrete dependency or implementation
  need exists. Phase 0 uses only `android-app/app`.
- Do not commit secrets, signing keys, tokens, private certificates,
  employee photos, receipt images or database dumps.
- Do not add production credentials or personal data to source control.
- Do not weaken tests or remove functionality to obtain a green build.

## Android architecture

- Language: Kotlin.
- UI: Jetpack Compose with Material 3.
- Package namespace: `com.officetrack`.
- Architecture: MVVM with clear presentation, domain and data boundaries
  when feature code is introduced.
- Phase 5 intentionally does not add Hilt or WorkManager.
- Tracking starts only after successful sign-in and stops at sign-out.
- Keep business logic out of composables.
- Prefer immutable UI state and explicit interfaces for future repositories.

## Gradle and Kotlin baseline

- Android Gradle Plugin: `9.5.3`.
- Gradle wrapper: `9.6.0`.
- Kotlin: `2.5.0`.
- Room: `2.8.5`.
- KSP: `2.3.16`.
- CameraX: `1.7.0`.
- Play Services Location: `21.4.0`.
- JDK: 17 for Gradle builds.
- Compile SDK: 37.
- Target SDK: 37.
- Minimum SDK: 26.
- Use the Gradle version catalog at `android-app/gradle/libs.versions.toml`.
- Keep the version combination reproducible and verify it with a build.

## Validation

Run commands from `android-app/`:

``` powershell
.\gradlew.bat projects
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat connectedDebugAndroidTest
```

For a connected device or emulator:

``` powershell
.\gradlew.bat installDebug
```

Do not claim a build or test passed unless it was actually run.

## Documentation

Update directly related documentation when behavior or architecture changes.
Keep these documents aligned with the actual code:

- `README.md`
- `docs/ARCHITECTURE.md`
- `docs/DEVELOPMENT_ROADMAP.md`
- `docs/SECURITY_PRIVACY.md`
- `CHANGELOG.md`

