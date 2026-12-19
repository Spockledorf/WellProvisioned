# Architecture

Offline-first, single-module Android app. Simple on purpose: the hard part is the data and the shopping-list math, not the plumbing.

## Stack

| Concern | Choice |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose, Material 3 (dynamic color on Android 12+) |
| Architecture | MVVM with unidirectional data flow: `ViewModel` exposes `StateFlow<UiState>`, UI sends events |
| Navigation | Navigation Compose (type-safe routes) |
| DI | Hilt |
| Storage | Room (SQLite), `exportSchema = true` |
| Settings | Preferences DataStore |
| Async | Kotlin coroutines and Flow |
| Serialization | kotlinx.serialization (seed, backup and restore) |
| Tests | JUnit, Turbine (Flow), MockK or fakes, Room in-memory, Compose UI tests |
| Build | Gradle Kotlin DSL with a version catalog (`gradle/libs.versions.toml`) |
| Min SDK | 26 |
| Target / compile SDK | Whatever current stable Android Studio generates |

Use the **latest stable** versions of everything. Take versions from the Android Studio-generated project and update them deliberately; do not invent version numbers from memory.

## Package layout (package-by-layer at the top, by-feature inside `ui`)

```
com.spockledorf.wellprovisioned
├── WellProvisionedApp.kt        // @HiltAndroidApp
├── MainActivity.kt
├── di/                          // Hilt modules; NetworkModule (link import, M9) and SyncModule (gist, M10) bind the only network uses
├── domain/                      // In the shared/ module (Kotlin Multiplatform, JVM + JS). PURE KOTLIN, no android.* imports
│   ├── platform/                // The few JVM-only calls (LocalDate, BigDecimal rounding, UUID, ISO durations) as expect/actual: java.time and BigDecimal on the JVM, hand-written on JS
│   ├── model/                   // Recipe, Ingredient, Unit, MealSlot, ShoppingItem, ...
│   ├── quantity/                // Quantity parsing, formatting, unit conversion
│   ├── cart/                    // Cart totals, estimated tax, prices as typed (M8)
│   ├── importer/                // Recipe text, ingredient lines and schema.org JSON-LD to an editor draft (M9)
│   ├── pantry/                  // Pantry rules: taking it off the list, restocking, aisle groups
│   ├── plan/                    // Weeks, week start, copy week, leftovers
│   ├── recipes/                 // Recipe filtering and the editor form
│   ├── repository/              // Repository interfaces
│   ├── shopping/                // Aggregation, regeneration merge, sorting, share text (SHOPPING_LIST_SPEC.md)
│   ├── backup/                  // The backup file: its rows, BackupCodec (JSON in and out) and BackupChecks; shared with the web app
│   └── sync/                    // Three-way merge rules (ThreeWayMerge), whole data sets (SyncMerge), the gist file's envelope (SYNC_SPEC.md, M10)
├── data/
│   ├── db/                      // Room database, entities, DAOs, converters, migrations
│   ├── repo/                    // Repositories (interfaces in domain, impls here)
│   ├── seed/                    // Reference-data and sample-data loaders
│   ├── pantry/                  // PantryStocker (checked items in) and PantryCook (cooked recipe out), with undo
│   ├── shopping/                // ShoppingListGenerator: plan to saved list, less the pantry
│   ├── backup/                  // Export and import: BackupManager (Room in a transaction), BackupEntities (rows to and from entities), files
│   ├── importer/                // RecipeImporter (text or link to a draft) and the HTTPS page fetcher (M9)
│   ├── sync/                    // Gist sync (M10): SyncCrypto (javax.crypto), GistApi, SyncStore, SyncManager
│   └── prefs/                   // DataStore
└── ui/
    ├── theme/
    ├── navigation/
    ├── components/              // Shared composables
    ├── plan/                    // week view, slot editor
    ├── recipes/                 // list, detail, editor, cook mode, import, add to plan, "Cooked it"
    ├── pantry/                  // Pantry tab and its add/edit dialog
    ├── shop/                    // list, cart bar, price dialog, add to cart
    └── settings/
```

The iPhone web app (M11) is the `web/` module, package `com.spockledorf.wellprovisioned.web`: Kotlin/JS writing plain HTML, using `shared/` for every rule.

```
web/src/jsMain/
├── kotlin/.../web/
│   ├── Main.kt          // entry point; registers the service worker
│   ├── WebApp.kt        // the page: tabs, plan, list, sync; rebuilt from the data on each change
│   ├── Views.kt         // what the screens show, from backup rows, with domain/ (tested in Node)
│   ├── WebSync.kt       // AppData (the data as backup JSON) and WebSync (join, sync, turn off) on GistSync
│   ├── WebCrypto.kt     // the sync file with Web Crypto and CompressionStream; same checks as SyncCrypto
│   ├── GistClient.kt    // the Gist API with fetch
│   ├── KeyValues.kt     // IndexedDB (and an in-memory version for tests)
│   └── Strings.kt       // the text, worded as strings.xml
└── resources/           // index.html (with its Content-Security-Policy), styles.css, sw.js, manifest, icons
```

The web app keeps its whole data set as one backup file (DATA_MODEL.md) in IndexedDB, so sync merges it directly; it is small enough to rewrite whole on each change.

Rules:
- `domain` has **no Android or Room imports**. This keeps the shopping-list engine fast to test on the JVM.
- UI talks to repositories only through ViewModels. Composables never touch DAOs.
- Room entities are separate from domain models; map at the repository boundary.
- IDs are `String` UUIDs (not auto-increment longs), so a future sync feature needs no migration.
- Dates are `java.time.LocalDate` (in `domain/`, `domain.platform.LocalDate`, the same type on the JVM); never store a date as text in a local format.
- Money is whole cents in a `Long`, rounded half up (M8). Quantities are `Double` plus a unit, never `Float`.

## Data flow

```
Room (source of truth)
   ↓ Flow
Repository  →  domain models
   ↓
ViewModel (combine flows → UiState)
   ↓ StateFlow
Compose screen  →  events  →  ViewModel  →  Repository  →  Room
```

The shopping list is a **derived** list: it is generated from the plan and recipes by the aggregation engine, then **persisted** with user state (checked, "have it", manual items) so edits survive. Regeneration merges by a stable key (see spec).

## Navigation

Top-level destinations (bottom bar): `Plan`, `Recipes`, `Shop`.
Nested: `RecipeDetail(id)`, `RecipeEditor(id?)`, `SlotEditor(date, slot)`, `Settings`, `ManageLists`.

## Error handling and UX rules
- Repositories return results; ViewModels map failures to a one-time `UiEvent` (snackbar). No crashes on bad input.
- Destructive actions (delete recipe, clear plan) use **undo snackbar**, not confirm dialogs, where possible.
- Every list screen has an empty state that tells the user what to do next.
- All strings in `strings.xml`. Support font scaling and TalkBack from the start.

## Build, test, run (Windows)

- Android Studio's bundled JDK is fine. Do not require a separate JDK install.
- From PowerShell: `.\gradlew.bat assembleDebug testDebugUnitTest lint :shared:allTests :web:allTests`
- From Git Bash: `./gradlew assembleDebug testDebugUnitTest lint :shared:allTests :web:allTests`
- `shared/` holds `domain/` and its tests (`commonTest`, in `kotlin.test`), which `:shared:allTests` runs on the JVM and on JavaScript in Node.js, so the web app is proven to compute the same as Android. Test data files the JavaScript tests cannot read from disk (the seed units, a saved recipe page) are compiled in by `:shared:generateSeedFixture`. Helpers both test suites use live in `shared/src/testFixtures`.
- Compose UI tests and Hilt tests run on Robolectric in `src/test`, so `testDebugUnitTest` (and CI) runs them. They use the debug-only `HiltTestActivity` and `TestInstallIn` modules that swap in an in-memory database and a fresh DataStore file.
- Instrumented tests (`connectedDebugAndroidTest`) need an emulator or device; run them only when asked, and say so if skipped. Nothing needs them at the moment: the Room migration test runs on Robolectric with the unit tests, building old versions from the exported schema JSON.

## CI

GitHub Actions on push and pull request: set up JDK, run `assembleDebug`, `testDebugUnitTest`, `lint`, `:shared:allTests`, `:web:allTests`. `pages.yml` builds `:web:site` and publishes it to GitHub Pages when `web/` or the code it uses changes. Cache Gradle. No secrets needed. Do not add signing keys to the repo.

## Security and privacy
- The network is used for two things only, and everything else works with no service or internet.
- Gist sync (M10), only once the user has set it up: HTTPS to `api.github.com` (and, for a file over 1 MB, the gist's raw URL on `gist.githubusercontent.com`, fetched without the token) through the platform HTTP client behind `GistApi`, so tests use a fake. 20-second timeouts, a 20 MB cap, no redirects. The gist file is AES-256-GCM encrypted with a passphrase-derived key (`javax.crypto`, no new library), so GitHub only stores ciphertext. The token and passphrase are sealed with an Android Keystore key, kept out of backups and device transfer, and never logged; a failed sync logs only the exception's type. Merge rules and the sync steps (`GistSync`) are in `domain/sync` in `shared/`, specified in `docs/SYNC_SPEC.md`, and run unchanged in the iPhone web app.
- The iPhone web app (M11) uses the same two hosts for sync and nothing else; its Content-Security-Policy allows only them and the site itself (`connect-src`; the site is asked only whether a newer app.js is out, on coming back to the app, so a home-screen app the iPhone kept running reloads to it), and the service worker caches only the app's own files, asking the site each time whether they changed. It sends no cookies, no referrer and no User-Agent of its own. The token is kept in IndexedDB, which the browser cannot protect like the Keystore (the Sync screen says so); the passphrase is not kept at all: only a non-extractable AES key derived from it, which the page can use but not read.
- "Import from link" (M9), when the user taps it. One HTTPS GET of that page with the platform HTTP client (no new library), a timeout and a size limit (2 MB read; http links are asked for over https; cleartext traffic is off); the page's schema.org Recipe data is read and nothing else is sent or kept. The fetcher sits behind `RecipeFetcher` so tests use a saved page and never the network. Everything else works with no service or internet; with no connection the import says so and suggests pasting the text instead.
- No analytics or third-party SDKs.
- Never commit `local.properties`, keystores, or `google-services.json` with real keys.
