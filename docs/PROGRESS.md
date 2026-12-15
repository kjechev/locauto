# Progress

Read `PLAN.md` first. Update this file at the end of every session.

| Phase | Code | Released |
|---|---|---|
| 1. Foundation | done | no |
| 2. All entry types | done | no |
| 3. Reminders | done | no |
| 4. Statistics | done | no |
| 5. Backup | done | no |
| 6. Polish | done, see "Open" | no |

All phases were built in one go, so the first release can be `v1.0.0`.

## Open

- The owner has to create the signing key and the GitHub secrets (`docs/RELEASING.md`), then tag.
- Tried on an emulator (all entry types except repair and expense, reminders with a notification, charts,
  backup and restore, both languages, dark theme). Not yet tried: a real phone, the real Google Drive app,
  photos, the GitHub workflows.

## Decisions that differ from or add to PLAN.md

- **Unit price.** Money stays in whole cents (hard rule 5), but pump prices have three decimals.
  `FuelTriad.displayUnitPrice` recovers the exact price from total / quantity.
- **Quantities** are stored in thousandths (`quantityMilli`), so sums are exact.
- **Odometer is required for fuel entries.** A fill without it would silently distort consumption.
- **Extra reminder columns:** `snoozedUntilOdometer` (needed for "snooze 500 km") and `fixedDate`
  (winter tires stay on 15 Nov instead of drifting with the day they were changed).
- **Snooze** in the notification opens a dialog in the app: Android shows at most three actions.
- **Second backup target, "one file".** Google Drive may not offer folders in Android's folder
  picker. Overwriting one document that was created in Drive works through the same framework.
- **Two full fills at the same odometer:** the second one is added to the previous stretch.
- **Combined fuel cost per 100 km** shows only once every fuel of the car has a measured stretch.
- **Debug builds** install as `com.kzhechev.locauto.debug`, next to the real app.
- **Compose BOM 2026.09 and Coil 3.6.3** instead of the newest: those need Android SDK 37.1.

## Changing the database

1. Raise `LocAutoDatabase.VERSION`, add a `Migration` to `MIGRATIONS`, build (writes `app/schemas/N.json`).
2. Extend the migration test in `DatabaseTest`.
3. Add the field with a default to the DTO in `BackupModels.kt` and to `TestData.seed()`.

Never change an existing schema file after a release.

## Building locally

Needs JDK 21 and the Android SDK (`local.properties`). `./gradlew :app:testDebugUnitTest :app:lintDebug`
