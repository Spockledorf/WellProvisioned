# Well Provisioned

> Plan the week. Stock the galley.

An Android app for keeping recipes, planning a week of meals, and getting a grocery list that builds itself, grouped by aisle and ready for the store. It is the app version of a Weekly Meal Planner and Grocery List spreadsheet.

**Status:** planning complete, ready for Claude Code to start building (Milestone 0).

## What's in this folder

| Path | What it is |
|---|---|
| `CLAUDE.md` | Instructions Claude Code reads automatically: stack, commands, conventions, working agreement |
| `STARTER_PROMPT.md` | Pre-flight checklist and the prompt to paste into Claude Code to begin |
| `docs/PLAN.md` | Goals, scope, screens, milestones M0 to M6 with checkboxes, open questions |
| `docs/ARCHITECTURE.md` | Tech stack, package layout, data flow, CI, privacy rules |
| `docs/DATA_MODEL.md` | Room entities, relations, backup format, migrations |
| `docs/SHOPPING_LIST_SPEC.md` | Quantity math and aggregation rules, with 20 worked examples to use as tests |
| `docs/SPREADSHEET_ANALYSIS.md` | What the original workbook does, its limits, and data-quality notes |
| `seed/reference_data.json` | Categories, units (with dimensions and conversions), aisles |
| `seed/sample_recipes.json` | 2 complete recipes plus 5 name-only stubs from the spreadsheet |
| `seed/sample_week.json` | The sample week of meals from the spreadsheet |
| `reference/` | The original spreadsheet (read-only reference) |

## Quick start
1. In Android Studio, create the project (see `STARTER_PROMPT.md`, "Before you start").
2. Open this folder in a terminal, run `claude`, and paste the prompt from `STARTER_PROMPT.md`.

## Tech
Kotlin, Jetpack Compose, Material 3, Room, Hilt, Navigation Compose, DataStore. Offline-first. Min SDK 26.
