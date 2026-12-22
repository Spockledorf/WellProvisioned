# Data Model

Room entities, shown in plain notation. All primary keys are `String` UUIDs. `createdAt` / `updatedAt` are epoch milliseconds (`Long`) and are on every top-level entity; sync (M10) uses `updatedAt` when both devices edited the same row.

## Reference data

```
Category      (id, name, sortOrder, isBuiltIn)
Aisle         (id, name, sortOrder)
Unit          (id, singular, plural, abbr, dimension, toBase?, baseUnit?, system?, isBuiltIn)
                dimension = VOLUME | WEIGHT | COUNT | SIZE
                system    = US | METRIC (VOLUME and WEIGHT only; drives metric display)
Tag           (id, name)                              // unique, case-insensitive
```

Seed values: `seed/reference_data.json`.

## Ingredients (the shared catalog)

```
Ingredient    (id, name, normalizedName, defaultAisleId, excludeFromShopping, isStaple)
```

- `normalizedName` is the lookup key (see the spec). The user's wording lives in `name`.
- `defaultAisleId` is what groups the shopping list. Users can change it; the choice sticks.
- `excludeFromShopping` is for items like water. `isStaple` is "always have it" (pantry feature, post-MVP).

## Recipes

```
Recipe        (id, name, categoryId?, prepMinutes?, cookMinutes?, servings?, calories?,
               directionsJson, notes, sourceUrl?, isFavorite, isComplete, createdAt, updatedAt)

RecipeTag     (recipeId, tagId)                        // many-to-many

RecipeIngredient (id, recipeId, sortOrder, quantity?, unitId?, ingredientId, prep?)
```

- `directionsJson` is an ordered list of step strings. A separate table is not needed for the MVP.
- `quantity` is `Double?`. Null means "to taste" or unspecified. The editor accepts `1/2`, `1 1/2`, `.5`, `½` and stores a `Double`.
- `prep` holds `"minced"`, `"fresh, chopped"`; it is shown with the ingredient but **ignored** when combining shopping items.
- `isComplete` is computed on save: has a name, at least one ingredient, and at least one direction step. Stub recipes from the seed are `false`, and the UI shows a small "incomplete" badge.

## Meal plan

```
MealPlanEntry (id, date, slot, type, recipeId?, text?, leftoversFromEntryId?, servingsOverride?, createdAt, updatedAt, position)
                slot = BREAKFAST | LUNCH | DINNER | SNACK
                type = RECIPE | NOTE | LEFTOVERS | EAT_OUT
```

- A meal (`date`, `slot`) holds any number of entries since M12, of any mix of types, listed by `position` (from 0), then `createdAt`, then `id`. Until M12 it was unique on `(date, slot)`; the Room table loses that index in database version 4.
- Only `RECIPE` entries contribute to the shopping list.
- Deleting a recipe that is in the plan converts those entries to `NOTE` with the recipe's name rather than silently losing the plan.

## Shopping list

```
ShoppingList  (id, startDate, endDate, generatedAt)

ShoppingItem  (id, listId, key, ingredientId?, displayName, aisleId?, linesJson,
               hasUnspecifiedAmount, status, isManual, sourceRecipeIdsJson, createdAt, updatedAt)
                status = NEED | HAVE_AT_HOME | BOUGHT
```

- `linesJson` holds the quantity lines that survived aggregation, e.g. `[{"q":1.5,"unit":"tsp"}]` or `[{"q":1,"unit":"cup"},{"q":8,"unit":"oz"}]` when units cannot be combined.
- `unit` in a line is a unit id; a unit that no longer exists reads back as a plain count. `hasUnspecifiedAmount` marks items where some recipe gave no amount ("salt, to taste"); see the spec.
- `aisleId` is null for items with no aisle yet (shown under "Other").
- `key` is stable across regeneration: `normalizedName` of the ingredient. Manual items use `manual:<uuid>`.
- **Regeneration merge:** for each aggregated key, update quantities and sources but **keep** `status`; keys that disappeared and were not `BOUGHT` are removed; manual items are untouched; keys that disappeared but were `BOUGHT` are kept so the user does not lose their trip record until they clear checked items.

## Pantry (schema version 2, M7)

```
PantryItem  (id, key, displayName, ingredientId?, aisleId?, quantity?, unitId?, alwaysHave, updatedAt)
```

- `key` is the normalized ingredient name, the same as a shopping item's key, and is unique: one row per ingredient. Saving under the name of another item replaces it.
- `quantity` null means "some", amount unknown. `alwaysHave` marks a staple that never goes on the list.
- `ingredientId`, `aisleId` and `unitId` are optional links (`SET NULL` on delete). A new item takes its ingredient's default aisle.
- **Making the list:** after the plan is added up, "always have" items are dropped; an amount is subtracted from the need of the same kind, converting units (`domain/pantry/PantryRules.kt`); enough at home takes the item off; "some", or an amount that cannot be compared (a can against cups), leaves the item on the list starting under "Already have".
- **Move checked items to pantry:** each bought amount adds to the pantry row in that row's unit, or replaces an amount of another kind; manual items go in by name. The items leave the list. One transaction, with undo.
- **Cooked it: update pantry** (recipe page): the recipe, scaled to the servings cooked, is added up like a list (ingredients left off shopping lists count too). For each pantry item it uses: an amount of the same kind is subtracted in the pantry's unit; using all of it, or more, removes the item; "some" or an amount that cannot be compared is offered unticked and removes the item if ticked. "Always have" items never change. One transaction, with undo (`domain/pantry/PantryUsage.kt`, `data/pantry/PantryCook.kt`).

## Cart (schema version 3, M8)

```
ShoppingItem  + priceCents?, unitPriceCents?, priceAmount?, priceUnitId?
LastPrice     (key, priceCents?, unitPriceCents?, priceAmount?, priceUnitId?, updatedAt)
```

- Money is whole minor units (cents) of the phone's currency, never a floating-point amount.
- A total has `priceCents` only. A price by weight or count has `unitPriceCents` per `priceUnitId` (lb, oz, kg, g or each) times `priceAmount`; its cost is rounded half up to the cent. All null: no price.
- `last_prices` is keyed by the normalized item name (as in the pantry) and holds the last price entered for it, to fill in next time.
- The cart is the checked (BOUGHT) items. Subtotal: the sum of their prices; checked items without a price are counted, not guessed. Estimated tax: subtotal times the sales tax setting, rounded half up; none at 0%. Estimated total: subtotal plus tax (`domain/cart/CartMath.kt`).
- Rebuilding the list keeps an item's price, as it keeps its check mark.

## Settings (DataStore, not Room)

`weekStart` (stored under `week_start_day` as `TODAY` for a rolling week, or a day name such as `MONDAY`; default `TODAY`, the rolling 7 days of PLAN.md section 4), `visibleSlots` (default Breakfast, Lunch, Dinner; never empty), `unitSystemPreference` (US | METRIC, default US), `themeMode` (SYSTEM | LIGHT | DARK), `salesTaxPercent` (0 to 30, default 6; 0 means no tax line), `hasSeededReferenceData`. Unknown stored values fall back to the defaults.

## Seeding
- Reference data (categories, units, aisles) is inserted on first run from `seed/reference_data.json`, which is packaged as an app asset. Inserts ignore existing rows, so user edits survive; `hasSeededReferenceData` is set only after a successful load.
- Units keep their seed ids (`tsp`, `cup`) because stored shopping lines refer to them. Categories and aisles get stable name-derived UUIDs, as do sample recipes, so loading the samples twice updates instead of duplicating.

## Migrations
- `WellProvisionedDatabase.VERSION` is the schema version; `Migrations.ALL` lists every migration. A JVM test checks they chain up to the version and that each version's exported schema is committed. `MigrationTest` (Robolectric, in the unit tests, so CI runs it) builds each old version from its exported JSON, adds rows, and opens it with the current database; Room then checks every table.
- Version 2 (M7): adds `pantry_items`. Nothing else changes.
- Version 3 (M8): adds four nullable price columns to `shopping_items` and the `last_prices` table.

## Indexes and constraints
- `Recipe(name)` index for search (consider FTS4 later).
- `RecipeIngredient(recipeId)`, `MealPlanEntry(date)`, `ShoppingItem(listId)` indexes.
- Foreign keys with `ON DELETE CASCADE` for `RecipeIngredient` and `RecipeTag`; `SET NULL` for optional links.

## Sync (M10): no schema change

Gist sync reuses the backup format (below) as its payload, encrypted, so it adds no tables or columns; the schema stays at version 3. Deletes need no tombstones: each device keeps a private copy of what it last synced, the **base**, as a backup-format file in no-backup storage (`noBackupFilesDir/sync_base.json`, never in Android backups or device transfer). A row in the base but missing on one side was deleted there. Rows merge three ways (base, this device, the gist) as `docs/SYNC_SPEC.md` describes; `updatedAt` decides only when both sides edited the same row (a tie or a missing timestamp keeps this device's version). Week start, meals shown and sales tax sync; theme and units stay per device.

The token, passphrase and gist ID are kept in the `sync` shared preferences (token and passphrase sealed with an Android Keystore key), which backups and device transfer leave out. "Turn off sync" deletes them and the base; the app's data stays.

## Backup format

A single JSON file with `schemaVersion`, and arrays for every table above (settings included). Import is **replace-all after confirmation**, wrapped in one transaction. Include a round-trip test: export, wipe, import, compare.

As built (M6; the file format and its checks in `shared/` `domain/backup/`, used by the web app too; reading and writing the database in the app's `data/backup/`):
- Top-level fields: `format` (always `"well-provisioned-backup"`), `schemaVersion` (2 since M7, 3 since M8, 4 since M12: several plan entries per meal, each with `position`; older files still restore: no pantry or last prices, the current tax rate stays, and each plan entry is first in its meal), `exportedAt`, `settings` (week start, meals shown, unit preference, theme, sales tax), then one array per table: `categories`, `aisles`, `units`, `tags`, `ingredients`, `recipes`, `recipeTags`, `recipeIngredients`, `mealPlanEntries`, `shoppingLists`, `shoppingItems` (with their price columns), `pantryItems`, `lastPrices`. Dates are ISO strings. Pretty-printed, rows in a stable order, so two backups diff cleanly.
- Import parses and checks the whole file before touching anything: unique ids, every reference present (recipe, ingredient, unit, aisle, list, leftovers source). A failure gives one of: not a backup, made by a newer version (`schemaVersion` above the app's), or damaged; data is unchanged.
- Then, in one transaction: delete every table (children first), insert parents first, insert plan entries without their leftovers links, then set the links. Settings are written after the transaction; unknown setting values are skipped. Unknown JSON fields are ignored, so a later version can add fields without breaking older ones.
- Files are picked with the system file picker (Storage Access Framework), so no storage permission. Files over 50 MB are refused.
- Tests: `BackupCodecTest` (the format and checks, on the JVM and JavaScript), `BackupRoundTripTest` (round trip, replace, bad files) and `SettingsTest` (through real files).

## Migrations
- `exportSchema = true`; commit the generated schema JSONs.
- Every schema change ships with a migration and a migration test. No `fallbackToDestructiveMigration`.
