# Well Provisioned: Product Plan

> **Tagline:** Plan the week. Stock the galley.
> An Android app that replaces a Weekly Meal Planner and Grocery List spreadsheet: keep your recipes, plan the week, and get a shopping list that builds itself.

Status: planning. Check boxes in this file as work lands (see "Working agreement" in `CLAUDE.md`).

---

## 1. Goals

1. Do everything the spreadsheet did, with no fragile formulas or tab-name matching.
2. Be fast and pleasant to use **in the store**: one hand, offline, big tap targets, grouped by aisle.
3. Work fully offline on one phone. No account needed. Every feature works with no service or internet; the network is used only for "Import from link" (M9), when tapped, and for optional gist sync (M10), when the user has set it up.
4. Be a clean, well-tested codebase that is easy to extend (sync, sharing, import) later.

## 2. From spreadsheet to app

| Spreadsheet piece | App feature | Notes |
|---|---|---|
| One tab per recipe (amount / measurement / ingredient, directions, prep and cook time, yield, calories, tags, comments) | **Recipe** with structured ingredients | Recipes are linked by ID, never by name. |
| Recipe Index with filters on Category and Tags | **Recipes screen**: search, category and tag filters, favorites | |
| Meal Planner: 7 days, a recipe for dinner, free-text lunch | **Plan screen**: week view with Breakfast, Lunch and Dinner slots (Breakfast can be hidden in Settings) | A slot holds any mix of recipes, notes, leftovers and eating out, in order (since M12; before, one of them). |
| Shopping List built from the week's recipes, "Need to Buy?" flag | **Shop screen**: generated list, grouped by aisle, check-off | Real quantity math, not text concatenation. |
| Recipe categories and Measurement types lists | **Settings > Manage lists** | Editable categories, units and aisles. |
| Share list (names and emails) | **Share list as text** (MVP), gist sync with an iPhone web app (M10, M11) | |

Full analysis of the workbook, including its limits and quirks, is in `docs/SPREADSHEET_ANALYSIS.md`.

## 3. Scope

### MVP (Must have)
- Create, edit, delete and duplicate recipes with structured ingredients
- Fraction-friendly quantity entry (`1/2`, `1 1/2`, `0.5`, unicode ½)
- Search and filter recipes (text, category, tag, favorites)
- Weekly plan: assign recipe / note / leftovers / eating out to each slot
- Generated shopping list for a chosen date range, combining duplicate ingredients correctly
- Shopping list grouped by aisle, with check-off, manual items, and "I already have this"
- Share the shopping list as plain text through the Android share sheet
- Local backup and restore (JSON export and import)
- First-run option to load the sample data in `seed/`

### Should have (soon after MVP)
All done; see the milestones.

Done:
- Servings per planned meal; scaled amounts flow into the shopping list (M9)
- Import a recipe from pasted or shared text (offline), or from a link using the page's schema.org Recipe data (M9)
- Cook mode: screen on, ingredients to tick, one step at a time (M9)
- US or metric units (M9)
- Copy a previous week's plan (M2)
- Light and dark themes, with Material You dynamic color on Android 12 and later (M6)
- Pantry staples ("always have") left off the list automatically (M7)

### Later (ideas)
- Home-screen widget for today's meals and the shopping list
- Recipe photo, photo or OCR import, barcode scan for pantry
- Nutrition totals per day, Wear OS glance

### Non-goals for now
- User accounts, ads, or a hosted backend (sync uses the user's own gist, M10)
- AI-generated recipes or plans
- Grocery delivery or price comparison integrations
- Tablet or foldable-specific layouts (should not break, but not designed for)

## 4. Screens

Bottom navigation with three destinations. Settings is reached from the top-bar overflow menu.

1. **Plan** (home)
   - Week strip with the date range (rolling 7 days by default; week start is configurable)
   - Each day shows Breakfast, Lunch and Dinner rows (any slot can stay empty; Breakfast can be hidden); tap to assign (since M12, tapping a planned recipe opens it, and Edit beside it changes it): pick recipe, type a note, mark leftovers (optionally from a specific day), mark eating out, or remove. Since M12 a meal holds several items, each on its own line with its own editor, and Add puts another in the meal
   - "Generate shopping list" action for the visible week
2. **Recipes**
   - Searchable list with category and tag filter chips; incomplete recipes flagged
   - Recipe detail: ingredients, directions, times, servings, calories, tags, notes, "Add to plan" and "Add ingredients to shopping list"
   - Recipe editor: ingredient rows (quantity, unit, name, prep note), reorderable; directions as numbered steps
3. **Shop**
   - Grouped by aisle, collapsible; checked items sink to the bottom
   - Add a manual item; swipe to mark "have it at home" or delete
   - Share and clear checked items
4. **Settings**
   - Manage categories, units, aisles; ingredient to aisle mapping
   - Week start day, meal slots shown (default: Breakfast, Lunch, Dinner; Snack off)
   - Backup and restore; load sample data

## 5. Milestones

Work in order. Each milestone ends with a green build, passing tests, and a short demo note in the PR or commit message.

### M0: Project foundation
- [x] Android Studio Compose project exists (package `com.spockledorf.wellprovisioned`, min SDK 26)
- [x] Gradle version catalog, Kotlin, Compose, Material 3, Hilt, Room, Navigation Compose, kotlinx-serialization, DataStore (AGP 9.5.3, Gradle 9.9.4, Kotlin 2.4.21: Hilt 2.61 cannot read Kotlin 2.5 metadata yet)
- [x] App theme, bottom-nav shell with three empty destinations
- [x] `.gitignore`, git repository, GitHub repository (`Spockledorf/WellProvisioned`; `origin`, branch `main`)
- [x] GitHub Actions: assemble, unit tests, lint on every push (`.github/workflows/ci.yml`; first green run on 2026-12-15)
- **Done when:** `./gradlew assembleDebug testDebugUnitTest lint` passes and the app launches to the three-tab shell.

### M1: Domain core (pure Kotlin, test first)
- [x] `Quantity` parsing and formatting (fractions, mixed numbers, unicode)
- [x] `Unit` model and conversion within VOLUME and WEIGHT
- [x] Ingredient name normalization
- [x] Shopping list aggregation per `docs/SHOPPING_LIST_SPEC.md`
- **Done when:** every example in the spec is a passing unit test, with no Android dependencies in this code.

### M2: Data layer
- [x] Room entities, DAOs, relations, migrations setup with schema export on (see `docs/DATA_MODEL.md`)
- [x] Repositories exposing `Flow`
- [x] Reference-data seeding (categories, units, aisles) on first run
- [x] Sample-data loader from `seed/*.json`
- [x] Repository and DAO tests (in-memory Room)
- Notes: the seed/ folder ships as app assets (no copies). The sample-data loader exists; the first-run "load sample data" choice is UI work for a later milestone. The instrumented migration test compiles but needs a device to run.

### M3: Recipes
- [x] Recipe list with search and filters
- [x] Recipe detail
- [x] Recipe editor with validation (name required, amounts parse, at least one ingredient to be "complete")
- [x] Duplicate and delete (with undo)
- Notes: the detail screen's "Add to plan" and "Add ingredients to shopping list" actions come with M4 and M5, which build those screens. Rows reorder with up/down buttons (accessible, no drag yet). The done-when is covered by `RecipeFlowTest`, which enters the recipe through the real UI.
- **Done when:** a user can enter the Spinach Feta Pizza recipe by hand and see it in the list and detail views.

### M4: Weekly plan
- [x] Week view and slot editor (recipe, note, leftovers, eating out)
- [x] Date range navigation; configurable week start
- [x] Copy last week
- Notes: the week starts today by default (rolling, like the spreadsheet's `=TODAY()`), or on a chosen weekday from the Plan menu, which also picks the meals shown (Settings screen comes later). Copy last week only fills empty slots and can be undone; clearing a slot can be undone too. Leftovers can name the earlier meal they come from. Picking a recipe fills the slot in one tap. "Add to plan" from a recipe and per-entry servings are not built yet. The done-when is covered by `PlanFlowTest`, which enters the whole sample week through the UI.
- **Done when:** the sample week from `seed/sample_week.json` can be recreated in the UI.

### M5: Shopping list
- [x] Generate from a date range using the aggregation engine
- [x] Aisle grouping and ingredient to aisle mapping
- [x] Check off, manual items, "have it at home", clear checked
- [x] Regeneration keeps check state and manual items
- [x] Share as text
- Notes: there is one current list. "Make shopping list" on the Plan menu, or "Make list for this week" on the Shop tab, builds it for a week; "Update from plan" rebuilds it for its own dates. Items go in their ingredient's default aisle from the recipe data; editing that mapping waits for the Settings screen. "Have it at home" and Delete are in each item's menu rather than on a swipe (swipe gestures can come with the M6 accessibility pass). A bought item that is now needed in a larger amount goes back on the list without the spec's "+1 tsp more" note, as section 7 allows. "Add ingredients to shopping list" from a recipe is not built yet. The done-when is covered by `ShoppingListGeneratorTest` (sample week, aisles, regeneration) and `ShopFlowTest` (the screens).
- **Done when:** generating the list for the sample week gives a correct, aisle-grouped list, and editing the plan then regenerating does not lose the user's check marks.

### M6: Polish and safety net
- [x] Backup and restore (JSON), with round-trip test
- [x] Empty states, error states, loading states
- [x] Accessibility pass (TalkBack labels, 48dp targets, contrast, font scaling)
- [x] App icon and name "Well Provisioned"
- [x] README screenshots
- Notes: backup, restore, theme, week start, meals shown and "Load sample data" live on a new Settings screen, opened from the menu on every tab (format in `DATA_MODEL.md`). The unit preference is stored and backed up but not shown until open question 4 is settled. Loading shows a spinner after 300 ms; a failed read shows an error message instead of crashing. `AccessibilityTest` walks every screen at 100% and 200% font size and requires a spoken label and a 48dp laid-out size on everything tappable; all screens passed without changes. The template colors became a navy, brass and teal palette (Android 11 and older; Android 12+ uses dynamic color), with `ThemeContrastTest` holding every text pair to WCAG AA. Swipe actions on shop items were not added: the item menu covers them and is easier with TalkBack. Instrumented tests were not run.

### M7: Pantry
What you keep at home, so the shopping list asks only for what is missing. Replaces the "Pantry staples" should-have.
- [x] Pantry rules in `domain/`, test-first: "always have" items never go on the list; an amount ("1 cup") is subtracted from what the plan needs, across units of the same kind; an item with no amount ("some") still goes on the list but starts under "Already have"
- [x] Pantry table: schema version 2, migration 1 to 2, migration test (runs on Robolectric in the unit tests, so CI covers it)
- [x] Making or updating the shopping list subtracts the pantry
- [x] Pantry tab: grouped by aisle; add, edit and delete (with undo); amount, unit and "always have"; empty state
- [x] Shop: "Move checked items to pantry" (adds the bought amounts, removes them from the list, with undo)
- [x] Backup and restore include the pantry (backup schemaVersion 2; version 1 files still restore)
- [x] Recipe: "Cooked it: update pantry" (added at the user's request): pick the servings cooked; what the recipe used comes off, items used up leave the pantry, unknown amounts are offered unticked; "always have" staples are untouched; with undo
- Not in M7: barcode scanning; cooking straight from the Plan tab.
- Notes: the pantry is a fourth tab between Recipes and Shop. Amounts are typed like recipe amounts ("1 1/2") with a unit. Subtraction converts within volume or weight; an amount that cannot be compared (a can against cups) puts the item under "Already have" for you to judge. The migration test now runs on Robolectric with the unit tests, so CI covers it. Robolectric never settles a dialog with a text field or switch at the phone size the other flow tests use, so the pantry dialog tests run at Robolectric's default size; on the emulator the dialog works, and the migration from version 1 kept the existing data. Instrumented tests were not run.
- **Done when:** with flour and "always have" salt in the pantry, making the list for the sample week asks only for the flour still missing and leaves salt off; moving checked items to the pantry and making the list again does not ask for them; a backup round trip keeps the pantry.

### M8: Cart subtotal
A running total while shopping.
- [x] Price on an item when it is checked off: a total, or a price per unit times an amount (for example $3.49/lb x 1.6 lb)
- [x] Running subtotal on the Shop tab, counting checked items with a price
- [x] Add something straight to the cart (not on the list) with its price
- [x] Remember the last price per item and fill it in next time
- [x] Sales tax percentage in Settings, 6% by default (the user's choice; 0 turns it off), giving an estimated total; one currency (the phone's)
- [x] Schema change with migration and test; backup includes prices
- **Done when:** checking off three items with prices, one priced by weight, shows the right subtotal, and the prices survive a backup round trip.
- Notes: money is whole cents, never a floating-point amount; per-unit prices round half up. A price is per lb, oz, kg, g or each; the amount and unit start from the list. Checked items without a price are counted under the subtotal, so it is clear the total is short. The last price is kept by item name, also after the list is cleared. The cart's Compose tests run at Robolectric's default size, as for the pantry dialogs. On the emulator, the migration to version 3 kept the list, and $2.50 + $3.49/lb x 1.6 lb gave $8.08, tax $0.48, total $8.56. Instrumented tests were not run.

### M9: Servings, cook mode, import, units
- [x] Settings: units, US customary by default, metric as an option; amounts on the recipe page, in cook mode and on the list follow it
- [x] Servings per planned meal: set in the slot editor; shown on the plan; the list scales with it
- [x] "Add to plan" from a recipe page: pick the day and meal (and servings)
- [x] "Cooked it: update pantry" from the Plan tab, using that meal's servings
- [x] Cook mode: screen stays on, ingredients to tick (scaled), one step at a time, "Cooked it" at the end; from the recipe page and the plan
- [x] Import from text, offline: paste, or share selected text from any app; ingredients and steps are split out and open in the editor to check before saving
- [x] Import from a link: one HTTPS request when tapped, read the page's schema.org Recipe; works by sharing a link to the app too. With no connection it says so and suggests pasting the text. The only network use in the app.
- **Done when:** a recipe planned for 8 instead of 4 doubles its list amounts; metric shows the list and recipe in g and ml; cook mode walks a recipe and ends in "Cooked it"; pasted recipe text and a saved recipe page (a test fixture, no network) both become a reviewable recipe; with the network unavailable the link import fails gracefully and nothing else is affected.

### M10: Sync through a GitHub gist (Android)
Decided by the user (2026-12-16): sync goes through one secret gist on the user's own GitHub account, so an iPhone web app (M11) can share the same data. Sync is optional; with it off, or with no connection, the app works exactly as before.

How it works:
- **One file in one gist.** `well-provisioned-sync.json` holds the whole data set in the backup format (DATA_MODEL.md), encrypted. Setup either creates a new secret gist or connects to an existing one by its ID.
- **Encrypted with a passphrase.** A secret gist is only unlisted: anyone with its URL can read it. The file is AES-256-GCM encrypted with a key derived from the user's passphrase (PBKDF2-HMAC-SHA256, salt and iteration count stored in the file header). The platform's `javax.crypto` does this on Android and the Web Crypto API does it in the browser, so no new library. GitHub only ever sees ciphertext. A wrong passphrase gives a clear message, never a crash or a wipe.
- **The token** is a GitHub token limited to gist access, which the user creates on github.com and pastes in. It can read and edit all of the user's gists, so it is encrypted with an Android Keystore key, never shown again, never written to backups or Android cloud backup, and removable with "Turn off sync". The passphrase is kept the same way, so a sync needs no typing.
- **Merge, not overwrite, and no schema change.** Each device keeps a private copy of the data as of its last sync (the base, in no-backup storage). A sync downloads the gist and compares base, this device and the gist row by row: a change on one side wins, an edit beats a delete, and when both sides edited the same row the newer `updatedAt` wins. A row in the base but missing on one side was deleted there, so deletes need no tombstones. The result replaces local data (only if nothing was edited meanwhile, else merge again), is uploaded if it differs from the gist, and becomes the new base. If another device uploaded at the same moment, its version is merged in too. Ticking an item on one phone and adding a recipe on the other both survive. Rules and examples: `docs/SYNC_SPEC.md`.
- **Settings:** week start, meals shown and sales tax sync; theme and units stay per device.
- **When it runs:** on "Sync now", and when sync is on, at app start and when leaving the app (skipped silently with no connection). The Settings row shows the last successful sync or the last problem (no connection, token refused, wrong passphrase, gist missing).
- **Network:** only `api.github.com` (and the gist's raw URL for files over 1 MB), HTTPS, platform HTTP client, timeouts and a size cap. No other host. The Gist API is free; nothing here uses GitHub Actions minutes.

Steps:
- [x] ~~Schema v4 with `updatedAt` everywhere and tombstones~~: not needed. A per-device base snapshot gives a three-way merge that sees deletes without schema changes (decided while writing the spec)
- [x] Domain (pure Kotlin, test first): the three-way merge rules in `domain/sync`, specified in `docs/SYNC_SPEC.md`, whose examples are tests
- [x] Whole data sets: recipes merge as a unit, duplicates are joined, rows still in use come back (`SyncMerge`, now in `shared/` `domain/sync`)
- [x] Encryption format (header, salt, iterations, nonce, ciphertext), with a known-answer test made with the browser's Web Crypto API, which the web app (M11) will reuse
- [x] Gist client behind an interface (tests use a fake; no network in tests): create, read, update, and a check for another device uploading at the same moment
- [x] Settings > Sync: start or join, Sync now, status, Sync automatically, the gist ID to copy, Change token (when it expires), Turn off sync; token and passphrase sealed with a Keystore key; excluded from backups and device transfer
- [x] Automatic sync at start and on leaving the app; failures never block the UI or crash the app
- [x] Two-device check with a real token, by the user (phone and emulator; see "Done when"). Done 2026-12-16: edits made on one device appear on the other after it syncs. A device picks up changes when it syncs: on opening the app, on leaving it, or on Sync now. There is no push from GitHub.
- **Done when:** two installs (phone and emulator) set up with the same gist converge after edits on both sides, including a delete on one and an edit on the other; a wrong passphrase or revoked token fails gracefully with nothing lost; the gist's content is unreadable without the passphrase; with no connection everything else works.

### M11: iPhone web app
There is no Mac, so no native iOS app (it would need Xcode). Instead: an offline web app the user opens once in Safari and adds to the home screen, syncing through the M10 gist.

- **Shared logic:** `domain/` moves into a Kotlin Multiplatform `shared` module used by both apps, so quantities, units, rounding and list building stay identical. Android behaviour must not change (its tests stay green).
- **UI technology:** **Decided (2026-12-16): plain HTML, written in Kotlin/JS,** after a spike on the user's iPhone. Plain HTML uses the phone's own text fields and checkboxes, is readable by VoiceOver, and downloads about 130 KB compressed (the shared rules included). Compose for web draws on a canvas that screen readers see as one empty element, downloads several MB, and looks like Android.
- **Target:** iPhone 12 or later on iOS 27 or later (the user's phone: iOS 27.2). Every browser feature the app needs is there (Web Crypto, CompressionStream, Wake Lock, IndexedDB, service workers), so no fallbacks. Since iOS 26, Chrome can also add the app to the home screen.
- **Offline:** a service worker caches the app; data lives in IndexedDB. The token is stored there too; the browser cannot protect it as well as the Keystore, which the Sync screen says. The passphrase is not stored: only a key made from it that the page can use but not read (a non-extractable Web Crypto key).
- **Scope:** recipes (view, add, edit), the plan, the shopping list with check-off, pantry, cook mode (screen kept on with the Wake Lock API), import from pasted text. Not in the web app: import from a link (browsers block reading other sites' pages), home-screen widget, sharing into the app, local backup files (sync is the copy).
- **Hosting:** GitHub Pages (`https://spockledorf.github.io/WellProvisioned/`), deployed by `.github/workflows/pages.yml` on standard `ubuntu-latest` only, when the web files change. The repository is public (open question 7).
- **Spike (2026-12-16):** two throwaway test pages in `spike/` (a separate Gradle build): plain HTML from Kotlin/JS, and Compose for web. On the user's iPhone (iOS 27.2) the HTML page installed to the home screen, kept its items offline, and derived the sync key in 130 ms; every feature check passed. The Compose page downloaded about 8 MB on the user's Android phone. `spike/` was deleted when the web app replaced it on Pages.
- **Shared code without changing Android:** `shared/` builds for the JVM and for JavaScript. The few JVM-only things `domain/` uses (date arithmetic, `BigDecimal` rounding, random UUIDs, ISO durations) sit behind small `expect` declarations: on the JVM they are the same `java.time` and `BigDecimal` calls as before, so Android's types and results do not change; on JavaScript they are small hand-written versions. No new library. The domain tests run on both the JVM and JavaScript, which is what proves the iPhone computes the same amounts, rounding and list.
- [x] Spike on the user's iPhone: the test pages tried in Safari and from the home screen, online and offline; plain HTML chosen
- [x] Shared module: `domain/` in a Kotlin Multiplatform `shared` module (JVM and JS), its tests on both; Android unchanged, its tests green
- [x] The backup format (`BackupCodec`, `BackupChecks`), sync merge and the gist file's envelope moved into `shared/` too, for the web app's sync; Room conversions and encryption stay in the app
- [x] The sync steps (`GistSync`) shared too, so both apps sync with the same code; Android's sync tests unchanged
- [x] Web app, first version (`web/`): IndexedDB storage, joining the gist and syncing (Web Crypto; opens Android's sync file, tested), offline service worker, home-screen icon, the plan and the shopping list, view only. Checked by the user on 2026-12-17: joined Android's gist on the iPhone, and the plan and list showed up
- [x] Web app: tick items off the list (as Android's checkbox: need and bought; "Already have" has none); synced a few seconds after the last tap, on leaving the app, and on coming back online
- [x] Web app: plan meals, as Android's slot editor: recipe (search, favorites first, one tap), note, leftovers (from a recipe meal in the last two weeks), eating out; servings; clear with undo. The list is still made on Android
- [x] Web app: Recipes tab, as Android's: by name, search (names and tags), Favorites filter; the recipe page (facts, tags, ingredients, steps, notes, source) and its heart. Amounts are in US units on the iPhone for now (the user's choice, 2026-12-18): the unit setting doesn't sync, and the web app has no Settings screen
- [x] Web app: add and edit recipes, with the shared editor rules (`RecipeForm.validate`) and the save rules Android's database applies (ingredients by normalized name, tags regardless of case, rows replaced, "complete" worked out); errors after Save; "Discard changes?" on leaving
- [ ] Web app, editing: pantry, cook mode, import from pasted text
- [ ] Two-device check: iPhone and Android phone, by the user
- **Done when:** on the user's iPhone the app installs from Safari to the home screen, opens in airplane mode, and a recipe, plan entry and list tick made there appear on the Android phone after sync, and the reverse.

### M12: Several items per meal, and links that open
Asked by the user on 2026-12-21: a meal can hold three or more things (a main, a side, a dessert). **Decided (2026-12-21):** any mix of recipes, notes, leftovers and eating out, each with its own servings; no fixed limit. Then: a recipe's source link opens in the browser, and a planned recipe opens its recipe page.

Today one item fills a meal, and three places rely on it: the database (a unique index on date and meal), the week view (`PlanCell` holds one entry), and sync (two devices filling the same meal keep only the newer, SYNC_SPEC example 20). All three change together, on both apps.

- **Order within a meal:** each entry gets a `position`; a meal lists its items by position, then by when they were added.
- **Old copies of the app:** the backup and sync format goes to schemaVersion 4. An app that only knows version 3 refuses a version 4 gist ("saved by a newer version"), so an old copy can never sync and silently drop the extra items. Version 3 files and gists still open, each entry first in its meal. **Install the new Android app before the web app goes live**, or Android will report "newer version" until it is updated.
- **Copy last week** copies into meals that are empty this week, all of a meal's items, as now; it never adds to a meal that has something.
- **The shopping list** counts every recipe in a meal, each with its own servings (the list already works entry by entry; tested again).
- **Links open:** tapping a recipe's source link opens the page in the phone's browser. This is the browser opening a page the user tapped, not the app reading it, so the network rule (CLAUDE.md) is unchanged.

- [x] Domain and format (`shared/`, test first): `position` on plan entries; the week view holds a list per meal; copying keeps whole meals; backup schemaVersion 4 with `position` (version 3 still reads); the merge keeps different items in the same meal (example 20) and the same thing once (20b, as when both phones load the sample week); SYNC_SPEC and DATA_MODEL updated. **Not pushed until Android holds several items** (next step): a gist with two items in one meal would fail to load into Android's current database
- [x] Android data: Room version 4 (the unique index on date and meal goes, `position` added), migration 3 to 4 and its test; the repository adds, edits, moves and removes single items, clears a meal and undoes both; copying adds whole meals; the list counts every recipe in a meal (tested). Until the screens change, they edit a meal's first item and leave any others alone
- [x] Android screens: the plan shows each item of a meal on its own line, each opening its own editor, and a meal with something has an Add button for another item (no separate meal page: one tap fewer for the usual one-dish meal). The editor edits or adds one item; "Item 2 of 3 in this meal" with Move up and Move down; Remove with undo on the plan. "Add to plan" from a recipe adds after what the meal holds and says what that is; undo takes off only the added recipe. "Cooked it" and cook mode work per recipe, from its editor. Compose tests
- [x] iPhone: the same plan and editor: each item on its own line with + for another, the editor for one item ("Item 2 of 3", move up and down), Remove with undo; checked in a phone-sized browser
- [x] Links, on both apps: a recipe's source opens in the browser when it is a web address (http, https or a bare `www.`; a shared, tested rule, so any other text, such as a cookbook's name or a `javascript:` address, stays plain text). On the plan, tapping a recipe opens its page and Back returns to the plan; an Edit button beside each recipe opens its editor. Notes, leftovers and eating out still open the editor when tapped. On Android the page belongs to the Plan tab, and cook mode from it uses the planned servings
- [ ] Two-device check by the user
- **Done when:** Tuesday's dinner with Chili, Cornbread and a "Salad" note shows on both phones after sync, in that order; the list counts both recipes; two phones adding to the same meal while apart keep both; an Android app from before M12 reports "newer version" instead of syncing a version 4 gist.

### M13+: Later
Pick from section 3 and add a milestone section here before starting.

## 6. Definition of done (every task)
- Builds and passes `./gradlew testDebugUnitTest lint`
- New logic has unit tests; new screens have at least one Compose UI test for the happy path
- No hard-coded user-facing strings (use string resources)
- No new dependency without a short justification in the commit message
- Docs and checkboxes updated

## 7. Open questions (ask the user, do not guess)
1. **GitHub:** **Decided:** `Spockledorf/WellProvisioned`, public since 2026-12-16 (private before). Push only with the user's go-ahead.
2. **Package name:** **Decided:** `com.spockledorf.wellprovisioned` (namespace and applicationId).
3. **Sync / sharing backend:** **Decided (2026-12-16):** one encrypted secret gist on the user's GitHub account (M10), shared with an iPhone web app (M11).
4. **Units:** **Decided:** US customary by default, with a Settings toggle to metric (M9).
5. **Slots:** **Decided:** show Breakfast, Lunch and Dinner by default. Breakfast is optional: it can be left empty and hidden in Settings. Snack exists in the model but is off by default.
6. **Distribution:** personal sideload only, or Google Play eventually? (Affects signing, privacy policy and store listing work.)
7. **Where the web app lives (M11):** **Decided (2026-12-16):** this repository, made public, served by GitHub Pages (free for public repositories). Before it went public, the original spreadsheet was moved out of the repository and its history, and commits were re-authored with the GitHub no-reply email.
