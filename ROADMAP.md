# Roadmap

Living document. Order agreed by UX and Coding (FINAL UX, 2026-12-24).
Target screens: [Zielbild-Canvas](https://claude.ai/artifact/439VSZc5gZXpfz27YXvF7T) (screens 0–7, dark only).
Requirement lists per PR live on the PR pages owned by UX, not here.

Every milestone ends in a state the user can actually use.

## Milestones

1. **Skeleton**: Gradle (Kotlin DSL), Jetpack Compose, dark theme with design tokens from the canvas, ktlint, detekt, Android Lint, Kover, empty start screen. Among the first parts:
   - **CI** (GitHub Actions): `ktlintCheck`, `detekt`, `lint`, `testDebugUnitTest` on every PR and every push to `main`.
   - **Guard test**: the app never opens the settings start page (`Settings.ACTION_SETTINGS`) as a target for permissions. Runs in CI and fails as soon as such a jump is added. Technique and ownership: Tester.
2. **Photo permission** (screen 0): `READ_MEDIA_IMAGES` including Partial Access (Android 14+), photo count from MediaStore. Every permission request goes to the system dialog only, including re-requests after denial and extending Partial Access. Opening the settings start page instead counts as a bug.
3. **Sorting** (screen 2): one photo at a time. Swipe left = Trash, swipe right = Treasure, plus large buttons, "Later" (skip) and "Undo". Decisions are persisted locally.
   - **Open point**: from here on, "Reset" after 2× denial (`clearApplicationUserData`) would wipe all decisions. Once decisions exist, the 2× screen must offer "Open App Info" instead of "Reset" (see PR 2 page, screen "Later: ratings exist").
4. **Trash review** (screen 3): list of Trash photos, restore single photos.
5. **Move to trash** (screen 3): confirm button ("N photos to trash"), then `MediaStore.createTrashRequest` (system dialog). Photos stay restorable for 30 days. Treasure photos never end up in the request.

## Later

- Progress and resume
- Goals (screen 4)
- Series and duplicates (screens 5/6)
- Filters (screenshots, size)
- Video (screen 7)
- Statistics
