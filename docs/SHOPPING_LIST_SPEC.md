# Shopping List Spec: quantity math and aggregation

This is the heart of the app and the biggest improvement over the spreadsheet, which only joined amounts as text (`2 Cups, 1 Teaspoon`). Build this **first**, in pure Kotlin under `domain/`, test-first. Every example below becomes a unit test.

## 1. Inputs and outputs

```kotlin
// One needed ingredient from one planned meal, already scaled
data class IngredientNeed(
    val ingredientKey: String,        // normalized ingredient name
    val displayName: String,
    val quantity: Double?,            // null = "to taste" / unspecified
    val unit: UnitDef?,               // null = no unit (e.g., "2 eggs")
    val sourceRecipeId: String,
    val excludeFromShopping: Boolean
)

data class QuantityLine(val quantity: Double, val unit: UnitDef?)

data class AggregatedItem(
    val ingredientKey: String,
    val displayName: String,
    val lines: List<QuantityLine>,    // 1+ lines if units cannot combine
    val hasUnspecifiedAmount: Boolean,
    val sourceRecipeIds: Set<String>
)

fun aggregate(needs: List<IngredientNeed>): List<AggregatedItem>
```

## 2. Scaling

For each `RECIPE` plan entry: `factor = (entry.servingsOverride ?: recipe.servings) / recipe.servings`. If the recipe has no `servings`, `factor = 1.0`. Multiply every ingredient quantity by `factor`. The same recipe planned on two days counts twice. Plan entries of type `NOTE`, `LEFTOVERS` and `EAT_OUT` contribute nothing.

## 3. Grouping and combining

1. **Drop** needs where `excludeFromShopping` is true (water).
2. **Group** by `ingredientKey`.
3. Inside a group, split lines by **compatibility class**:
   - `VOLUME`: all volume units combine (convert to ml, sum).
   - `WEIGHT`: all weight units combine (convert to g, sum).
   - `COUNT`: combines only with the **identical** unit (cloves with cloves, cans with cans).
   - `SIZE` (small/medium/large): combines only with the identical size.
   - **No unit** (plain count, "2 eggs"): combines only with other no-unit lines.
4. **Never convert across classes.** Volume and weight depend on density; `1 cup milk` and `8 oz milk` stay as two lines.
5. Lines with `quantity == null` do not add; they set `hasUnspecifiedAmount = true`. If a group has no numeric lines at all, show just the name.
6. The result keeps **one line per compatibility class** that appeared, in the order: no-unit, SIZE, COUNT, VOLUME, WEIGHT.

## 4. Choosing the display unit (volume and weight)

After summing in the base unit, pick the display unit. Use US customary unless **every** input in that class was metric (or the user prefers metric in settings).

Volume ladder (US): `tsp` → `tbsp` → `cup`
- `< 3 tsp` → show in tsp
- `3 tsp` up to `< 4 tbsp` (that is, `< 1/4 cup`) → tbsp
- `>= 4 tbsp` (`>= 1/4 cup`) → cup
- Use an **epsilon of 0.5%** when comparing, because `3 tsp` is `0.99999 tbsp` in floating point.

Weight ladder (US): `oz` → `lb` (`>= 16 oz` → lb).
Metric: `ml` → `l` (`>= 1000 ml`), `g` → `kg` (`>= 1000 g`).

Fractions in display: round to the nearest **friendly fraction** within 2%: `1/8, 1/4, 1/3, 3/8, 1/2, 5/8, 2/3, 3/4, 7/8`. If nothing is within 2%, drop to the next smaller unit and try again; if still not friendly, show a decimal rounded to 2 places. Show mixed numbers (`1 1/2`), not improper fractions.

Metric units (`ml`, `l`, `g`, `kg`) use **decimals, never fractions**: up to 2 decimal places with trailing zeros trimmed (`1.2 l`, `750 g`).

Amounts **converted** into metric from US units (the user prefers metric, or the class mixed systems and shows metric) round to kitchen steps, since the conversion is approximate anyway (M9): ml and g to the nearest `0.5` below 10, whole numbers below 100, the nearest `5` below 1000; l and kg to the nearest `0.05`. Never round down to zero: the smallest is `0.5`. So 2 cups is `475 ml` (473.18), 2 tbsp `30 ml`, 1/2 tsp `2.5 ml`, 4 lb `1.8 kg`. Amounts written in metric are not rounded.

Pluralize the unit from the unit's `singular` / `plural` fields: quantity `<= 1` uses singular (`1 cup`, `1/2 cup`), otherwise plural (`2 cups`).

## 5. Worked examples (these are the tests)

Quantities use the seed data; many come straight from the sample recipes.

| # | Needs (ingredient: quantity) | Result |
|---|---|---|
| 1 | Salt 1/2 tsp (Pizza) + Salt 1/2 tsp (Pancakes) | Salt: **1 tsp** |
| 2 | Egg 1 large + Egg 1 large | Egg: **2 large** |
| 3 | Garlic 1 clove + Garlic 2 cloves | Garlic: **3 cloves** |
| 4 | Baking powder 2 tsp + 1 tsp | **1 tbsp** (3 tsp) |
| 5 | Oil 2 tbsp + Oil 1/4 cup (= 4 tbsp) | **3/8 cup** (6 tbsp) |
| 6 | Salt 1/2 tsp + Salt 1/2 tsp + Salt 1 tsp | **2 tsp** |
| 7 | Flour 1 cup four times | **4 cups** (cup is the top of the volume ladder, so it stays in cups) |
| 8 | Milk 1 cup + Milk 8 oz | Two lines: **1 cup** and **8 oz** (never combined) |
| 9 | Red onion 1 small + Red onion 1 small + Red onion 1 large | **2 small** and **1 large** |
| 10 | Butter 8 oz + Butter 8 oz | **1 lb** |
| 11 | Spinach 2 cup, scaled x1.5 | **3 cups** |
| 12 | Feta 1/4 cup scaled x1.5 = 0.375 cup | **3/8 cup** |
| 13 | Cinnamon: quantity null in A, 1/2 tsp in B | **1/2 tsp** plus the flag "plus some, to taste" |
| 14 | Cinnamon: null only | Name only, no amount |
| 15 | Water 3/4 cup (`excludeFromShopping`) | Not on the list |
| 16 | Plan has Tacos on two days | Tacos' ingredients counted **twice** |
| 17 | Plan entry is `EAT_OUT`, `NOTE` or `LEFTOVERS` | Contributes nothing |
| 18 | Metric-only: Flour 250 g + 500 g | **750 g** |
| 19 | Metric-only: Milk 600 ml + 600 ml | **1.2 l** |
| 20 | 7 tbsp (non-friendly in cups: 0.4375 cup is 7/16) | Falls back: **7 tbsp** |

Fix any arithmetic you find in this table while writing the tests; the **rules** above win over the table if they disagree, and note the correction in the commit message.

### Clarifications (decided while implementing M1)

These follow the written rules where the text and the examples disagreed or were silent.

- **Friendly amounts** include whole numbers and mixed numbers (whole plus one friendly fraction). "Within 2%" is measured against the whole value.
- **One line per class** (3.6) means one line per distinct unit for SIZE and COUNT: `2 small` and `1 large` stay two lines (example 9).
- **`each`** (blank abbreviation) is the same as no unit. A VOLUME or WEIGHT unit with no `toBase` behaves like a COUNT unit.
- **The 0.5% epsilon** applies to every ladder step, so `999 ml` shows `1 l`.
- **Decimal fallback** stays in the unit the ladder chose. In practice, above about 1 tbsp the step down nearly always finds a friendly amount (`0.43 cup` shows `6 7/8 tbsp`), so decimals mostly appear for tiny amounts.
- **Unit labels:** a unit with a real abbreviation shows it unchanged (`2 tsp`, `8 oz`); a unit whose abbreviation is the word itself pluralizes from `singular` and `plural`, judged on the displayed amount (`1/2 cup`, `4 cups`, `3 cloves`).
- **Metric** means every combined amount uses a unit with `system = METRIC` (new seed field), or the user prefers metric.
- **Examples 11, 12, 16 and 17** are tested through `PlanNeeds.needsFor`, since scaling and entry types are applied there before `aggregate`.
- **Result order** from `aggregate` is display name A to Z; aisle order (section 8) is applied by the data layer.

## 6. Ingredient identity (normalization)

`normalizedName` = lowercase, trim, collapse internal whitespace, remove punctuation, then a light singularization for the last word (`eggs` → `egg`, `tomatoes` → `tomato`, `berries` → `berry`; leave words ending in `ss` or `us`, and a small exceptions list).

- **Do not** try fuzzy matching in the MVP. `Olive or canola oil` and `Oil` are different ingredients; the user can pick an existing ingredient while typing in the editor (autocomplete from the catalog), which is how duplicates are avoided.
- Prep text (`minced`, `fresh, chopped`) is **not** part of the identity. That is why the seed splits `Minced garlic` into ingredient `Garlic` + prep `minced`.
- Post-MVP: an "ingredient aliases" table to merge names (`scallions` and `green onions`).

## 7. Regeneration and persistence

The list is saved so check marks survive. Regeneration (when the plan or a recipe changes, or the user taps Refresh):

1. Run `aggregate` over the date range.
2. For each result, upsert a `ShoppingItem` by `key = ingredientKey`: update lines, name and sources; **keep** `status`.
3. Items whose key is gone: remove if status is `NEED` or `HAVE_AT_HOME`; **keep** if `BOUGHT`.
4. Manual items are never touched.
5. If an item was `BOUGHT` and the new total is **larger** than what was bought, set status back to `NEED` and keep a note of the extra (`+1 tsp more`). Keep this rule simple; if unsure, flip back to `NEED`.

## 8. Sorting
Aisle `sortOrder`, then display name A to Z. Within the Shop screen, `BOUGHT` items sink to the bottom of their aisle; `HAVE_AT_HOME` items go to a collapsed "Already have" section.

## 9. Sharing as text

```
Well Provisioned: Shopping list (Dec 14 to Dec 20)

PRODUCE
[ ] Garlic: 3 cloves
[ ] Red onion: 2 small
...
```

One heading per aisle, unchecked items only, `[ ]` markers so it pastes well into a messaging app.
