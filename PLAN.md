# LocAuto — Car Logbook for Android

Personal, offline-first Android app for logging everything about multiple cars: fuel/charging, services, repairs, tires, expenses, with automatic consumption/cost calculations, reminders, charts, and file/Google Drive backups. **No server, no accounts, no network code.**

The owner is not an Android developer. You (Claude Code) build the whole thing. He installs it by downloading a signed APK from GitHub Releases onto his phone. Optimise for: correctness of data, never losing data, easy install/update.

---

## Hard rules (never break these)

1. **No server, no INTERNET permission.** The app must not declare `android.permission.INTERNET`. Google Drive is reached only through Android's Storage Access Framework (see Backup).
2. **Never lose user data.**
   - Room schema is exported (`room.schemaLocation`) and committed.
   - Every schema change ships with a written `Migration` + a migration test. **Never** use `fallbackToDestructiveMigration`.
   - Import (restore) always creates an automatic safety backup first.
3. **`applicationId` = `com.kzhechev.locauto`** — must never change after the first release (changing it = a different app, data not carried over).
4. **Release signing key never changes.** Same keystore for every release, otherwise updates fail and the user must uninstall (= data loss).
5. Money is stored as `Long` minor units (cents). Odometer as `Int` km. Dates via `java.time` (`LocalDate` / `Instant`), stored as epoch day / epoch millis.
6. All user-facing strings in `strings.xml` — **English (default) and Bulgarian (`values-bg`)**. No hard-coded UI text.
7. Decimal input must accept both `,` and `.` (Bulgarian users type commas).
8. Keep it lightweight: no Firebase, no analytics, no ads, no crash-reporting SDKs.

---

## Tech stack

Use current stable versions and a Gradle version catalog (`libs.versions.toml`).

- Kotlin, Jetpack Compose, Material 3 (dynamic color optional, toggle in settings)
- Single `app` module, package-by-feature, MVVM (ViewModel + `StateFlow`), Kotlin Coroutines/Flow
- Room (+ KSP) for persistence
- Hilt for DI
- Navigation Compose
- WorkManager for reminders and auto-backup
- DataStore (Preferences) for settings
- Vico for charts
- Coil for image loading
- kotlinx.serialization for backup JSON
- `minSdk 26`, `targetSdk`/`compileSdk` = latest stable
- Tests: JUnit, Turbine, Room in-memory DB, `MigrationTestHelper`

---

## Settings & localisation

- Theme: System / Light / Dark (+ "Dynamic colors" switch on Android 12+).
- Language: System / English / Български — via `AppCompatDelegate.setApplicationLocales` + `locales_config.xml` (per-app language).
- Currency: **EUR only for now**, but format through a single `MoneyFormatter` so adding currencies later is trivial.
- Units: km, L, kWh, kg (CNG).

---

## Data model

### Vehicle
`id, name, make, model, year?, plate?, vin?, photoPath?, initialOdometer, energyTypes (set), tankCapacityL?, lpgTankCapacityL?, batteryCapacityKwh?, archived (bool), createdAt`

`EnergyType` enum: `PETROL, DIESEL, LPG, CNG, ELECTRIC`.
A car can have several (e.g. PETROL+LPG, PETROL+ELECTRIC for PHEV). A non-plug hybrid is just PETROL.

### Entry (common record)
`id, vehicleId, type, date, odometer?, totalCost (cents)?, note?, createdAt, updatedAt`

`EntryType`: `FUEL, SERVICE, REPAIR, TIRES, EXPENSE, ODOMETER`

Type-specific detail tables (1:1 with Entry):

- **FuelDetails**: `energyType, quantity (L / kWh / kg), unitPrice (cents)?, isFull, missedPrevious, station?`
  Any two of quantity/unitPrice/totalCost compute the third.
- **ServiceDetails**: `shop?` + child rows **ServiceItem**: `kind, details?`
  `ServiceItemKind`: `ENGINE_OIL, OIL_FILTER, AIR_FILTER, CABIN_FILTER, FUEL_FILTER, SPARK_PLUGS, TIMING_BELT, BRAKE_PADS, BRAKE_DISCS, BRAKE_FLUID, COOLANT, TRANSMISSION_OIL, BATTERY, LPG_FILTERS, OTHER`
  For `ENGINE_OIL` details: brand, viscosity (e.g. 5W-30), litres.
- **RepairDetails**: `description, parts?, shop?`
- **TireDetails**: `action (SWAP / NEW_SET / ROTATION / REPAIR), tireSetId?`
  **TireSet**: `id, vehicleId, name, season (SUMMER/WINTER/ALL_SEASON), brand?, size?, dotYear?, active` — km per set is computed from swap entries.
- **ExpenseDetails**: `category`
  `ExpenseCategory`: `INSURANCE_LIABILITY (ГО), INSURANCE_CASCO (Каско), VIGNETTE, ROAD_TAX, INSPECTION (ГТП), WASH, PARKING, FINE, TOLL, ACCESSORIES, OTHER`
- **ODOMETER**: just a reading (no cost) — lets the user update km for reminders without another record.

### Attachment
`id, entryId, filePath, createdAt` — photos (receipts, invoices, dashboard).
Taken via system camera intent (`ActivityResultContracts.TakePicture`, **no CAMERA permission declared**) or the Photo Picker. Stored in app-internal storage, downscaled to max 1600px long edge, JPEG ~80%. Deleted with their entry.

### Reminder
`id, vehicleId, title, linkedServiceItem?, linkedExpenseCategory?, intervalKm?, intervalMonths?, dueDate?, dueOdometer?, lastDoneDate?, lastDoneOdometer?, notifyDaysBefore (default 14), notifyKmBefore (default 1000), enabled, snoozedUntil?`

- By date, by km, or both = "whichever comes first".
- Recurring when an interval is set: next due = last done + interval.

### Current odometer
`currentOdometer(vehicle) = max(initialOdometer, max odometer of all entries)`.
On save, if odometer < previous known reading for that car → show warning (allow override, e.g. for back-dated entries; validate against neighbours by date).

---

## Calculations (pure Kotlin, fully unit-tested)

### Consumption — "full-to-full", computed **per vehicle per energy type**
1. Take FUEL entries for (vehicle, energyType) with odometer, sorted by odometer then date.
2. The first `isFull` entry only sets the anchor.
3. Accumulate quantity of every fill after the anchor. When a fill with `isFull` arrives: segment = (anchor → this fill); `distance = odo − anchorOdo`, `quantity = sum of fills in the segment including this one`.
4. If any fill in the segment has `missedPrevious = true`, the segment is **invalid** (not counted); the current full fill becomes the new anchor.
5. Segment consumption = `quantity / distance * 100` → L/100km, kWh/100km, kg/100km.
6. Average = `Σ quantity of valid segments / Σ distance of valid segments * 100` (distance-weighted, not a mean of ratios).
7. Dual-fuel note: for PETROL+LPG, each fuel is computed independently over total km driven — display as "petrol per 100 km" and "LPG per 100 km". Show cost/100km combined too.

Edge cases to test: no full fills, single fill, partial-only, missedPrevious, same odometer twice, entries edited/deleted out of order, decimal precision.

### Costs
- Totals per month / year / category / vehicle.
- Fuel cost per 100 km (per energy type and combined).
- Total cost per km = all costs / (currentOdometer − first recorded odometer).

### Reminder estimation
- Average daily km = linear estimate from odometer readings in the last 90 days (fallback: all-time; requires ≥ 2 readings over ≥ 7 days).
- For km-based reminders show "≈ X km / ≈ N days left" and the estimated date.
- A reminder is **due-soon** if `daysLeft ≤ notifyDaysBefore` or `kmLeft ≤ notifyKmBefore` (or estimated days ≤ notifyDaysBefore); **overdue** if past either limit.

---

## Reminders & notifications

- Request `POST_NOTIFICATIONS` (Android 13+) when the user first enables a reminder — explain why first.
- Daily `PeriodicWorkRequest` (~09:00 local) checks all reminders and posts notifications (one per reminder, grouped per car). Also re-evaluate right after any entry is saved.
- Notification actions: **Done** (opens prefilled entry), **Snooze** (1 day / 1 week / 500 km).
- When the user saves a SERVICE entry containing a `linkedServiceItem` (or an EXPENSE of a `linkedExpenseCategory`), offer: "Mark reminder 'Oil change' as done?" → updates lastDone and rolls the next due.
- Built-in templates the user can add per car with one tap (editable):
  - Oil + oil filter — 15 000 km or 12 months
  - ГТП / Technical inspection — yearly
  - ГО / Liability insurance — yearly
  - Vignette — yearly
  - Road tax — yearly
  - Winter tires on — 15 Nov; summer tires on — 1 Mar (yearly, date-based)
  - Timing belt — user-set km/years
  - LPG filters — 15 000 km (only if car has LPG)

---

## Backup & restore (no server)

### Format: `locauto-backup-YYYYMMDD-HHmm.zip`
```
manifest.json   { "app": "LocAuto", "backupFormat": 1, "dbSchemaVersion": N, "appVersion": "x.y.z", "exportedAt": ISO-8601, counts... }
data.json       all tables, kotlinx.serialization DTOs (not Room entities directly)
photos/         attachment & vehicle images, referenced by relative path
```
- `backupFormat` is versioned; importer must be able to read all older formats.

### Manual
- **Export**: `ACTION_CREATE_DOCUMENT` → user picks location (can be Google Drive, Downloads, etc.).
- **Import**: `ACTION_OPEN_DOCUMENT` → validate manifest → show preview (cars/entries/photos counts, date) → confirm → **auto safety backup to app storage** → replace all data in one transaction → restore photos. Merge is out of scope for v1.

### Automatic (Google Drive without OAuth)
- In settings, user taps "Choose backup folder" → `ACTION_OPEN_DOCUMENT_TREE` → picks a folder in Google Drive (Drive appears in the system picker) → `takePersistableUriPermission`.
- Periodic WorkManager job (daily by default; options: daily / weekly / off), constraint: battery not low. Writes a new zip to that folder, keeps the newest **7** (configurable), deletes older LocAuto backups only.
- Settings show "Last backup: date — OK / failed (reason)". Notify on failure (e.g. permission revoked). "Back up now" button.
- Note in UI: Drive uploads the file when the phone is online.

### Android system backup
- Enable `dataExtractionRules` / `fullBackupContent` including the Room DB and DataStore as an extra safety net (photos may exceed quota — exclude them).

---

## Screens

1. **Garage** — list of cars (photo, name, current km, next reminder badge). Archive/unarchive. Add car.
2. **Car dashboard** — current km, avg + last consumption per energy type, cost this month / this year, cost per km, upcoming/overdue reminders, quick-add buttons (Fuel, Service, Expense, Odometer).
3. **History** — timeline of entries with icons; filters by type, category and date range; search in notes.
4. **Add/Edit entry** — type picker, then type-specific form. Prefill: today, current km, last unit price for that energy type. Attach photos. Delete with confirmation.
5. **Statistics** — per car and date range:
   - Consumption over time (line, per energy type)
   - Monthly costs (stacked columns by category)
   - Costs by category (horizontal bars + totals)
   - Summary numbers (total distance, total cost, avg consumption, cost/km)
6. **Reminders** — per car, sorted by urgency; add from template or custom.
7. **Tire sets** — per car, km per set, which set is mounted.
8. **Settings** — theme, dynamic colors, language, backup (manual/auto/folder/status), about (version).

UX: bottom navigation inside a car (Dashboard / History / Stats / Reminders), FAB for add, empty states with hints, edge-to-edge, works on large phones and in dark mode.

---

## Build, signing & release (GitHub Actions)

- Repo: private GitHub repo (owner provides it).
- Workflows:
  - `ci.yml` — on push/PR: build, lint, unit tests.
  - `release.yml` — on tag `v*`: run tests, build **signed release APK**, attach to a GitHub Release named after the tag.
- Signing via secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Gradle reads them from env; local debug builds use the debug key.
- `versionCode` = GitHub run number (monotonic); `versionName` = tag without `v`.
- R8/minify enabled for release with correct keep rules (serialization, Room).
- Write `docs/RELEASING.md` with step-by-step for a non-Android person:
  1. Generate keystore once with `keytool` (exact command), **store keystore + passwords in a password manager and an offline copy** — losing it means no more updates.
  2. Base64-encode it and add the 4 secrets in GitHub.
  3. Create a release: `git tag v1.0.0 && git push --tags`.
  4. On the phone: open the Release, download the APK, allow "Install unknown apps" for the browser once, install. Updates install over the top, data preserved.
  5. Optional: Obtainium for auto-updates from GitHub Releases.

---

## Testing requirements

- Unit tests for every calculator (consumption, costs, reminder estimation/due logic, money/decimal parsing incl. comma input).
- Room DAO tests (in-memory).
- Migration tests for every schema version from v1 onward.
- Backup round-trip test: seed DB + photos → export → wipe → import → assert identical data.
- Import of a malformed/old-format zip must fail gracefully without touching existing data.
- CI must be green before a release tag builds.

---

## Delivery phases

Each phase ends with a working, tagged release the owner can install.

1. **Foundation** — project skeleton, version catalog, Hilt, Room v1 schema (full model above, so later phases avoid migrations where possible), theming (light/dark/dynamic), EN/BG + language switch, CI + signed release workflow + `RELEASING.md`. Features: Garage, add/edit car, FUEL entries for all energy types, consumption calculation, basic car dashboard. → `v0.1.0`
2. **All entry types** — SERVICE, REPAIR, TIRES (+ tire sets), EXPENSE, ODOMETER; History with filters; photo attachments. → `v0.2.0`
3. **Reminders** — model, templates, notifications, done/snooze, km estimation, link to entries. → `v0.3.0`
4. **Statistics** — Vico charts, summaries, date-range filter. → `v0.4.0`
5. **Backup** — export/import zip, auto-backup to chosen folder (Google Drive), system backup rules, round-trip tests. → `v0.5.0`
6. **Polish** — empty states, validation messages, accessibility (content descriptions, font scaling), performance with ~5 000 entries, final review of BG translations. → `v1.0.0`

At the start of each session: read this file, check which phase is in progress (see `docs/PROGRESS.md`, keep it updated), continue from there. Ask the owner before changing anything under "Hard rules".