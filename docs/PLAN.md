# Well Provisioned: Product Plan

> **Tagline:** Plan the week. Stock the galley.
> An Android app that replaces a Weekly Meal Planner and Grocery List spreadsheet: keep your recipes, plan the week, and get a shopping list that builds itself.

Status: planning. Check boxes in this file as work lands (see "Working agreement" in `CLAUDE.md`).

---

## 1. Goals

1. Do everything the spreadsheet did, with no fragile formulas or tab-name matching.
2. Be fast and pleasant to use **in the store**: one hand, offline, big tap targets, grouped by aisle.
3. Work fully offline on one phone. No account needed for the MVP.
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
- Scale a recipe's servings; scaled amounts flow into the shopping list
- Pantry staples ("always have") that are left off the list automatically
- Import a recipe from a web page link using the page's schema.org Recipe data
- Copy a previous week's plan
- Cook mode (screen on, step-by-step, tick off ingredients)
- Light and dark themes with Material You dynamic color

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
- [ ] `.gitignore`, git repository, GitHub repository (ask the user before creating). `.gitignore` and the local repository are done; `Spockledorf/WellProvisioned` exists on GitHub, but no remote is added and nothing is pushed yet
- [ ] GitHub Actions: assemble, unit tests, lint on every push. The workflow is in `.github/workflows/ci.yml`; tick this after its first green run on GitHub
- **Done when:** `./gradlew assembleDebug testDebugUnitTest lint` passes and the app launches to the three-tab shell.

### M1: Domain core (pure Kotlin, test first)
- [ ] `Quantity` parsing and formatting (fractions, mixed numbers, unicode)
- [ ] `Unit` model and conversion within VOLUME and WEIGHT
- [ ] Ingredient name normalization
- [ ] Shopping list aggregation per `docs/SHOPPING_LIST_SPEC.md`
- **Done when:** every example in the spec is a passing unit test, with no Android dependencies in this code.

### M2: Data layer
- [ ] Room entities, DAOs, relations, migrations setup with schema export on (see `docs/DATA_MODEL.md`)
- [ ] Repositories exposing `Flow`
- [ ] Reference-data seeding (categories, units, aisles) on first run
- [ ] Sample-data loader from `seed/*.json`
- [ ] Repository and DAO tests (in-memory Room)

### M3: Recipes
- [ ] Recipe list with search and filters
- [ ] Recipe detail
- [ ] Recipe editor with validation (name required, amounts parse, at least one ingredient to be "complete")
- [ ] Duplicate and delete (with undo)
- **Done when:** a user can enter the Spinach Feta Pizza recipe by hand and see it in the list and detail views.

### M4: Weekly plan
- [ ] Week view and slot editor (recipe, note, leftovers, eating out)
- [ ] Date range navigation; configurable week start
- [ ] Copy last week
- **Done when:** the sample week from `seed/sample_week.json` can be recreated in the UI.

### M5: Shopping list
- [ ] Generate from a date range using the aggregation engine
- [ ] Aisle grouping and ingredient to aisle mapping
- [ ] Check off, manual items, "have it at home", clear checked
- [ ] Regeneration keeps check state and manual items
- [ ] Share as text
- **Done when:** generating the list for the sample week gives a correct, aisle-grouped list, and editing the plan then regenerating does not lose the user's check marks.

### M6: Polish and safety net
- [ ] Backup and restore (JSON), with round-trip test
- [ ] Empty states, error states, loading states
- [ ] Accessibility pass (TalkBack labels, 48dp targets, contrast, font scaling)
- [ ] App icon and name "Well Provisioned"
- [ ] README screenshots

### M7+: Should-haves and later
Pick from section 3 in priority order and add a milestone section here before starting.

## 6. Definition of done (every task)
- Builds and passes `./gradlew testDebugUnitTest lint`
- New logic has unit tests; new screens have at least one Compose UI test for the happy path
- No hard-coded user-facing strings (use string resources)
- No new dependency without a short justification in the commit message
- Docs and checkboxes updated

## 7. Open questions (ask the user, do not guess)
1. **GitHub:** ~~username, and public or private repository?~~ **Decided:** `Spockledorf/WellProvisioned`, public, created by the user (empty). Add the remote and push only with the user's go-ahead.
2. **Package name:** **Decided:** `com.spockledorf.wellprovisioned` (namespace and applicationId).
3. **Sync / sharing backend** (later): Firebase, Supabase, or a Google Drive file? Decide before starting any sync work.
4. **Units:** US customary only, or metric too? The seed includes both; the UI may show a preference.
5. **Slots:** **Decided:** show Breakfast, Lunch and Dinner by default. Breakfast is optional: it can be left empty and hidden in Settings. Snack exists in the model but is off by default.
6. **Distribution:** personal sideload only, or Google Play eventually? (Affects signing, privacy policy and store listing work.)
