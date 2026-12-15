# Well Provisioned: Product Plan

> **Tagline:** Plan the week. Stock the galley.
> An Android app that replaces a Weekly Meal Planner and Grocery List spreadsheet: keep your recipes, plan the week, and get a shopping list that builds itself.

Status: planning. Check boxes in this file as work lands (see "Working agreement" in `CLAUDE.md`).

---

## 1. Goals

1. Do everything the spreadsheet did, with no fragile formulas or tab-name matching.
2. Be fast and pleasant to use **in the store**: one hand, offline, big tap targets, grouped by aisle.
3. Work fully offline on one phone. No account needed for the MVP. Every feature works with no service or internet; only "Import from link" (M9) uses the network, and only when tapped.
4. Be a clean, well-tested codebase that is easy to extend (sync, sharing, import) later.

## 2. From spreadsheet to app

| Spreadsheet piece | App feature | Notes |
|---|---|---|
| One tab per recipe (amount / measurement / ingredient, directions, prep and cook time, yield, calories, tags, comments) | **Recipe** with structured ingredients | Recipes are linked by ID, never by name. |
| Recipe Index with filters on Category and Tags | **Recipes screen**: search, category and tag filters, favorites | |
| Meal Planner: 7 days, a recipe for dinner, free-text lunch | **Plan screen**: week view with Breakfast, Lunch and Dinner slots (Breakfast can be hidden in Settings) | A slot holds a recipe, a note, leftovers, or eating out. |
| Shopping List built from the week's recipes, "Need to Buy?" flag | **Shop screen**: generated list, grouped by aisle, check-off | Real quantity math, not text concatenation. |
| Recipe categories and Measurement types lists | **Settings > Manage lists** | Editable categories, units and aisles. |
| Share list (names and emails) | **Share list as text** (MVP), household sync (later) | |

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
- Household sync and shared list (needs a backend decision, see Open Questions)
- Home-screen widget for today's meals and the shopping list
- Recipe photo, photo or OCR import, barcode scan for pantry
- Nutrition totals per day, Wear OS glance

### Non-goals for now
- User accounts, ads, or cloud storage
- AI-generated recipes or plans
- Grocery delivery or price comparison integrations
- Tablet or foldable-specific layouts (should not break, but not designed for)

## 4. Screens

Bottom navigation with three destinations. Settings is reached from the top-bar overflow menu.

1. **Plan** (home)
   - Week strip with the date range (rolling 7 days by default; week start is configurable)
   - Each day shows Breakfast, Lunch and Dinner rows (any slot can stay empty; Breakfast can be hidden); tap to assign: pick recipe, type a note, mark leftovers (optionally from a specific day), mark eating out, or clear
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
- [x] `.gitignore`, git repository, GitHub repository (`Spockledorf/WellProvisioned`, private; `origin`, branch `main`)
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

### M10+: Later
Pick from section 3 and add a milestone section here before starting.

## 6. Definition of done (every task)
- Builds and passes `./gradlew testDebugUnitTest lint`
- New logic has unit tests; new screens have at least one Compose UI test for the happy path
- No hard-coded user-facing strings (use string resources)
- No new dependency without a short justification in the commit message
- Docs and checkboxes updated

## 7. Open questions (ask the user, do not guess)
1. **GitHub:** **Decided:** `Spockledorf/WellProvisioned`, private. Push only with the user's go-ahead.
2. **Package name:** **Decided:** `com.spockledorf.wellprovisioned` (namespace and applicationId).
3. **Sync / sharing backend** (later): Firebase, Supabase, or a Google Drive file? Decide before starting any sync work.
4. **Units:** **Decided:** US customary by default, with a Settings toggle to metric (M9).
5. **Slots:** **Decided:** show Breakfast, Lunch and Dinner by default. Breakfast is optional: it can be left empty and hidden in Settings. Snack exists in the model but is off by default.
6. **Distribution:** personal sideload only, or Google Play eventually? (Affects signing, privacy policy and store listing work.)
