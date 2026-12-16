# Starter Prompt for Claude Code

## Before you start (about 10 minutes, one time)

1. **Create the Android project in Android Studio**
   - New Project, then **Empty Activity** (the Jetpack Compose one).
   - Name: `Well Provisioned`. Package name: `com.spockledorf.wellprovisioned`. Language: Kotlin. Minimum SDK: API 26. Build configuration language: Kotlin DSL.
   - Save location: `%USERPROFILE%\Projects\WellProvisioned`.
   - If Studio complains that the folder is not empty, create the project in `...\Projects\WellProvisioned_tmp`, then move everything from it into `WellProvisioned`. Where both have a `.gitignore`, keep ours and append any extra lines from Studio's copy. Then delete the `_tmp` folder.
2. Let Gradle **sync finish**, then run the empty app once on an emulator or your phone to prove the toolchain works.
3. Make sure Claude Code is installed. If you want Claude Code to help create the GitHub repository later, install the GitHub CLI and run `gh auth login`.
4. Open a terminal in `%USERPROFILE%\Projects\WellProvisioned`, run `claude`, and paste the prompt below. Starting in plan mode is a good idea for the first message.

Do not start Claude Code before step 1 is done: it will not scaffold the Gradle project for you, by design (Android Studio's generated wrapper and version catalog are the reliable starting point).

---

## The prompt (copy everything in the box)

```text
We're starting Well Provisioned, an offline-first Android meal planner and grocery-list app that replaces a spreadsheet.

Read CLAUDE.md first, then docs/PLAN.md, docs/ARCHITECTURE.md, docs/DATA_MODEL.md and docs/SHOPPING_LIST_SPEC.md in full. Skim docs/SPREADSHEET_ANALYSIS.md and the files in seed/. Do not edit anything in reference/ (the original spreadsheet; kept out of git).

Step 1: Check in with me before coding.
- Confirm the Android project exists (settings.gradle.kts, app/, gradlew.bat, gradle/libs.versions.toml). If it doesn't, stop and tell me what's missing.
- Summarize your understanding of the app in 10 lines or fewer.
- List anything ambiguous, and ask me the open questions in PLAN.md section 7 that block you right now (GitHub username and public/private, whether to keep the package name com.spockledorf.wellprovisioned, default meal slots). Then wait for my answers.

Step 2: Milestone M0, project foundation.
- Add the dependencies from ARCHITECTURE.md to the version catalog (Hilt, Room, Navigation Compose, DataStore, kotlinx.serialization, test libraries). Use the latest stable versions compatible with the Studio-generated project; don't invent version numbers.
- Create the package layout from ARCHITECTURE.md, the app theme (Material 3, dynamic color), and a bottom-nav shell with three empty destinations: Plan, Recipes, Shop.
- Merge our .gitignore with the one Android Studio generated. git init if there's no repo, and make the first commit.
- Add the GitHub Actions workflow (assembleDebug, testDebugUnitTest, lint).
- Do NOT create the GitHub repository or push anything. When M0 is green, show me the exact gh commands you'd run and wait for my go-ahead.

Step 3: Milestone M1, domain core, strictly test-first.
- In domain/ (pure Kotlin, no Android imports), implement Quantity parsing and formatting, unit conversion, ingredient-name normalization, and the shopping-list aggregation engine exactly as docs/SHOPPING_LIST_SPEC.md describes.
- Write the unit tests first. Every one of the 20 worked examples in the spec must be a test. If you find arithmetic in the spec that is wrong, tell me, follow the written rules, and note the correction in the commit message.
- Commit after each green step.

Ground rules: follow the working agreement in CLAUDE.md, tick the checkboxes in docs/PLAN.md as things land, run ./gradlew assembleDebug testDebugUnitTest lint before saying anything is done, and report real results. Say clearly what you did not run. Stop after M1 and give me a short report: what's done, what passed, anything you changed from the plan, and what you recommend for M2.
```
