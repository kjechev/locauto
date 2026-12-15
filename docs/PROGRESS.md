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

All phases were built in one go and released as `v1.0.0` (database schema 1).

**After 1.0 (schema 2, not released yet):** car catalog, OBD2 sync, automatic reminders, new look.

## Open

- The owner has to create the signing key and the GitHub secrets (`docs/RELEASING.md`), then tag.
- Tried on an emulator (all entry types except repair and expense, reminders with a notification, charts,
  backup and restore, both languages, dark theme). Not yet tried: a real phone, the real Google Drive app,
  photos, the GitHub workflows.

- OBD2 was tried only with a simulated adapter (debug builds list "OBDII (demo)"). It still needs a real
  adapter in a real car.
- The catalog has no models sold only in 2016–2024, see `tools/car-catalog/README.md`.

## Added after 1.0

- **Catalog.** `assets/cars.tsv`, read by `CarCatalog`. It only fills in the form, nothing links to it.
- **OBD2.** `core/obd` speaks ELM327 and is free of Android; `data/obd/ObdAdapters` connects to an already
  paired classic Bluetooth adapter. Wi-Fi adapters would need the INTERNET permission (hard rule 1). The app
  only reads, it never clears codes. Most cars do not share their odometer, so it is estimated from the growth
  of "distance since codes cleared" and the user confirms it.
- **Automatic reminders.** `AutoReminders` plans them for new entries; an existing reminder keeps its own
  interval and one that was switched off stays off. The usual intervals are listed there.
- **Look.** `ui/common/Cockpit.kt` holds the gauge, the counter and the dark panel. Titles and numbers use Exo 2.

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
