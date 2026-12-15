# Well Provisioned

> Plan the week. Stock the galley.

An Android app for keeping recipes, planning a week of meals, and getting a grocery list that builds itself, grouped by aisle and ready for the store. It is the app version of a Weekly Meal Planner and Grocery List spreadsheet.

**Status:** MVP complete (M0 to M6), plus the pantry (M7), the cart subtotal (M8), and servings, cook mode, import and units (M9). Offline, single user, no account; the internet is used only when you tap "Get recipe" on a link.

| Plan | Recipes | Recipe | Cook mode | Pantry | Shopping list | Cart | Settings |
|---|---|---|---|---|---|---|---|
| <img src="docs/screenshots/plan.png" width="160" alt="The week plan, with breakfast, lunch and dinner for each day"> | <img src="docs/screenshots/recipes.png" width="160" alt="The recipe list with search and filters"> | <img src="docs/screenshots/recipe.png" width="160" alt="A recipe with its ingredients"> | <img src="docs/screenshots/cook.png" width="160" alt="Cook mode: a recipe's ingredients as a checklist, scaled to the servings"> | <img src="docs/screenshots/pantry.png" width="160" alt="The pantry, grouped by aisle, with an amount and an always-have staple"> | <img src="docs/screenshots/shop.png" width="160" alt="The shopping list grouped by aisle"> | <img src="docs/screenshots/cart.png" width="160" alt="Checked items with prices and the cart subtotal, estimated tax and total"> | <img src="docs/screenshots/settings.png" width="160" alt="Settings with backup and restore"> |

## What it does
- **Recipes:** name, category, tags, servings, ingredients with amounts and units; search, filter, favorites. Add one to the plan from its page.
- **Import:** paste a recipe (or share its text to the app) and it is split into ingredients and steps for you to check, all offline. Or give a link: the app fetches that one page, once, and reads its recipe data.
- **Cook mode:** the screen stays on; tick off the ingredients (scaled to the servings you are cooking), then one step at a time, ending in "Cooked it".
- **Plan:** a week of breakfast, lunch and dinner (breakfast can be hidden); recipes (with servings per meal), notes, leftovers or eating out; copy a week.
- **Units:** US customary by default, or metric in Settings; amounts converted from US units round to kitchen steps (a cup shows as 235 ml, not 236.59 ml).
- **Shopping list:** built from the plan, amounts added up across recipes and units, grouped by aisle. Check things off, mark what you have at home, add your own items, share it as text. Rebuilding keeps your check marks.
- **Cart:** price checked items as you shop (a total, or per lb or kg times the weight) and see the subtotal, an estimated sales tax (6% by default, in Settings) and the estimated total. Prices are remembered for next time.
- **Pantry:** what you keep at home, with amounts or "always have". The shopping list asks only for what is missing, checked items can go straight into the pantry after a trip, and "Cooked it" on a recipe takes out what you used.
- **Backup:** save everything to a JSON file and restore it on another phone (Settings).
- Light and dark themes, TalkBack labels, large-font support.

## What's in this folder

| Path | What it is |
|---|---|
| `app/` | The Android app |
| `CLAUDE.md` | Instructions Claude Code reads automatically: stack, commands, conventions, working agreement |
| `STARTER_PROMPT.md` | Pre-flight checklist and the prompt to paste into Claude Code to begin |
| `docs/PLAN.md` | Goals, scope, screens, milestones M0 to M6 with checkboxes, open questions |
| `docs/ARCHITECTURE.md` | Tech stack, package layout, data flow, CI, privacy rules |
| `docs/screenshots/` | The README screenshots, taken on an emulator with the sample data |
| `docs/DATA_MODEL.md` | Room entities, relations, backup format, migrations |
| `docs/SHOPPING_LIST_SPEC.md` | Quantity math and aggregation rules, with 20 worked examples to use as tests |
| `docs/SPREADSHEET_ANALYSIS.md` | What the original workbook does, its limits, and data-quality notes |
| `seed/reference_data.json` | Categories, units (with dimensions and conversions), aisles |
| `seed/sample_recipes.json` | 2 complete recipes plus 5 name-only stubs from the spreadsheet |
| `seed/sample_week.json` | The sample week of meals from the spreadsheet |
| `reference/` | The original spreadsheet (read-only reference) |

## Build
Open the folder in Android Studio and run the `app` configuration, or from a terminal:

```
./gradlew assembleDebug testDebugUnitTest lint
```

To try it with data, open Settings from the ⋮ menu and choose "Load sample recipes and week".

## Tech
Kotlin, Jetpack Compose, Material 3, Room, Hilt, Navigation Compose, DataStore. Offline-first. Min SDK 26.
