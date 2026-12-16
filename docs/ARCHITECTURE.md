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
├── di/                          // Hilt modules; NetworkModule binds the only network use (M9)
├── domain/                      // PURE KOTLIN, no android.* imports
│   ├── model/                   // Recipe, Ingredient, Unit, MealSlot, ShoppingItem, ...
│   ├── quantity/                // Quantity parsing, formatting, unit conversion
│   ├── cart/                    // Cart totals, estimated tax, prices as typed (M8)
│   ├── importer/                // Recipe text, ingredient lines and schema.org JSON-LD to an editor draft (M9)
│   ├── pantry/                  // Pantry rules: taking it off the list, restocking, aisle groups
│   ├── plan/                    // Weeks, week start, copy week, leftovers
│   ├── recipes/                 // Recipe filtering and the editor form
│   ├── repository/              // Repository interfaces
│   └── shopping/                // Aggregation, regeneration merge, sorting, share text (SHOPPING_LIST_SPEC.md)
├── data/
│   ├── db/                      // Room database, entities, DAOs, converters, migrations
│   ├── repo/                    // Repositories (interfaces in domain, impls here)
│   ├── seed/                    // Reference-data and sample-data loaders
│   ├── pantry/                  // PantryStocker (checked items in) and PantryCook (cooked recipe out), with undo
│   ├── shopping/                // ShoppingListGenerator: plan to saved list, less the pantry
│   ├── backup/                  // Export and import
│   ├── importer/                // RecipeImporter (text or link to a draft) and the HTTPS page fetcher (M9)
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

Rules:
- `domain` has **no Android or Room imports**. This keeps the shopping-list engine fast to test on the JVM.
- UI talks to repositories only through ViewModels. Composables never touch DAOs.
- Room entities are separate from domain models; map at the repository boundary.
- IDs are `String` UUIDs (not auto-increment longs), so a future sync feature needs no migration.
- Dates are `java.time.LocalDate`; never store a date as text in a local format.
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
- From PowerShell: `.\gradlew.bat assembleDebug testDebugUnitTest lint`
- From Git Bash: `./gradlew assembleDebug testDebugUnitTest lint`
- Compose UI tests and Hilt tests run on Robolectric in `src/test`, so `testDebugUnitTest` (and CI) runs them. They use the debug-only `HiltTestActivity` and `TestInstallIn` modules that swap in an in-memory database and a fresh DataStore file.
- Instrumented tests (`connectedDebugAndroidTest`) need an emulator or device; run them only when asked, and say so if skipped. Nothing needs them at the moment: the Room migration test runs on Robolectric with the unit tests, building old versions from the exported schema JSON.

## CI

GitHub Actions on push and pull request: set up JDK, run `assembleDebug`, `testDebugUnitTest`, `lint`. Cache Gradle. No secrets needed. Do not add signing keys to the repo.

## Security and privacy
- Planned (M10): gist sync is the second and last network use. HTTPS to `api.github.com` (and the gist's raw URL for files over 1 MB) through the platform HTTP client behind an interface, so tests use a fake. The gist file is AES-256-GCM encrypted with a passphrase-derived key (`javax.crypto`, no new library); the token is encrypted with an Android Keystore key and excluded from backups. Merge rules are pure Kotlin in `domain/sync`, specified in `docs/SYNC_SPEC.md`. M11 moves `domain/` into a Kotlin Multiplatform `shared` module for the iPhone web app; see PLAN.md.
- Until then, the network is used for one thing only: "Import from link" (M9), when the user taps it. One HTTPS GET of that page with the platform HTTP client (no new library), a timeout and a size limit (2 MB read; http links are asked for over https; cleartext traffic is off); the page's schema.org Recipe data is read and nothing else is sent or kept. The fetcher sits behind `RecipeFetcher` so tests use a saved page and never the network. Everything else works with no service or internet; with no connection the import says so and suggests pasting the text instead.
- No analytics or third-party SDKs.
- Never commit `local.properties`, keystores, or `google-services.json` with real keys.
