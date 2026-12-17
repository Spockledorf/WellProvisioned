# CLAUDE.md: Well Provisioned

Android meal-planning and grocery-list app. Replaces a spreadsheet: recipes, then a weekly plan, then an auto-built shopping list. Offline-first, no accounts; optional sync through the user's own GitHub gist (M10) with an iPhone web app (M11; no Mac, so no native iOS). Tagline: *Plan the week. Stock the galley.*

## Read these first (in order)
1. `docs/PLAN.md`: goals, scope, screens, milestones, open questions
2. `docs/ARCHITECTURE.md`: stack, package layout, rules
3. `docs/DATA_MODEL.md`: Room entities and backup format
4. `docs/SHOPPING_LIST_SPEC.md`: the quantity and aggregation rules; **build this first, test-first**
5. `docs/SPREADSHEET_ANALYSIS.md`: where the app came from and what to fix
6. `seed/*.json`: reference data, sample recipes, sample week

## Stack (short)
Kotlin, Jetpack Compose + Material 3, MVVM with `StateFlow`, Navigation Compose, Hilt, Room, DataStore, kotlinx.serialization. Min SDK 26. Package `com.spockledorf.wellprovisioned`. Use latest stable versions via the Gradle version catalog; take versions from the Android Studio-generated project, never invent them.

## Commands (Windows)
- PowerShell: `.\gradlew.bat assembleDebug testDebugUnitTest lint :shared:allTests :web:allTests`
- Git Bash: `./gradlew assembleDebug testDebugUnitTest lint :shared:allTests :web:allTests`
- `:shared:allTests` runs the domain tests on the JVM and on JavaScript (Node.js, downloaded by Gradle); `testDebugUnitTest` does not run them. `:web:allTests` runs the iPhone web app's tests in Node.js; `:web:site` builds the site GitHub Pages serves.
- Instrumented tests need an emulator or device. Run `connectedDebugAndroidTest` only when asked; otherwise say they were not run.
- Use Android Studio's JDK. Do not ask the user to install another. Gradle 9.9.4 runs on Studio's bundled Java 25 or on the Java 21 Studio downloaded (`%USERPROFILE%\.jdks\jbr-21.0.13.1`). Compilation uses a Java 21 toolchain, which Gradle finds there automatically.
- No Gradle daemon toolchain (`gradle-daemon-jvm.properties`): it would need a JDK-download plugin, and the build doesn't need it.

## Working agreement
- **Plan before big changes.** For anything touching more than a few files, state the plan and the milestone it belongs to, then proceed.
- **Work milestone by milestone** in `docs/PLAN.md`. Tick the checkboxes there as work lands. Do not start the next milestone until the current one's "Done when" is true.
- **Test first for `domain/`.** Every example in `docs/SHOPPING_LIST_SPEC.md` becomes a unit test before the implementation.
- **Small commits** with clear messages (`feat:`, `fix:`, `test:`, `docs:`, `chore:`). Commit after each working step. Never commit a broken build.
- **Verify before claiming done:** run build, unit tests and lint, and report the actual results. If something was not run, say so.
- **No new dependency** without a one-line justification in the commit message. Prefer the platform and the libraries already listed.
- **Ask, do not guess,** on the open questions in `docs/PLAN.md` section 7 (distribution, and where the web app is hosted; GitHub, package name, slots, units and the sync backend are decided there).
- **Do not create the GitHub repository, push, or add a remote** without the user's explicit go-ahead.
- Keep `docs/` accurate: update it when a decision changes.

## Code conventions
- Kotlin official style; 4-space indent; no wildcard imports; explicit visibility on public API.
- `domain/` lives in `shared/` (Kotlin Multiplatform: the Android app and the M11 web app) and is pure Kotlin: **no** `android.*`, Room or Hilt imports, and no `java.*` outside `domain/platform/` (the JavaScript build fails on them).
- UI strings in `strings.xml`. Composables are stateless where practical (state hoisted to ViewModels). Previews for reusable components.
- IDs are `String` UUIDs. Quantities are `Double` plus a unit, never `Float`. Dates are `java.time.LocalDate` on Android; in `domain/` import `domain.platform.LocalDate`, which on the JVM is a typealias for it.
- Room: `exportSchema = true`, commit schema JSONs, write a migration and a migration test for every schema change, never use destructive fallback.
- Handle errors with results and one-time UI events; no crashes on bad input. Destructive actions use an undo snackbar.
- Accessibility: content descriptions, 48dp touch targets, support font scaling, check contrast.

## Do not
- Add analytics, ads or third-party SDKs, or use the network for anything except two things the user decided: importing a recipe from a link the user tapped (M9: one HTTPS request per tap, size-limited), and gist sync once the user has set it up (M10: HTTPS to `api.github.com` and the gist's raw URL only, encrypted content, token kept in the Android Keystore and never in backups or logs). No other host, no other network use. Everything else must work with no service or internet, and with sync off.
- Commit secrets, keystores, `local.properties`, or real `google-services.json`.
- Commit the original spreadsheet or anything personal. The repository is public. The spreadsheet is kept outside it (`reference/` is git-ignored) and is read-only reference.
- Incur any charge on the user's GitHub account (free plan, public repo). Use only standard `ubuntu-latest` runners within the free Actions allowance: no larger runners, macOS or Windows runners, extra matrix jobs, scheduled workflows, or always-on artifact uploads. Never suggest adding a payment method or raising a budget.
- Rename the package or applicationId without asking.
- Use the spreadsheet's tab-name lookups, text-joined amounts, or fixed row caps as a design. They are the problems being fixed.

## Definition of done (every task)
Builds, unit tests and lint pass; new logic has tests; new screens have a happy-path Compose test; strings are in resources; docs and checkboxes updated; the change is committed.
