# Well Provisioned

> Plan the week. Stock the galley.

An Android app for keeping recipes, planning a week of meals, and getting a grocery list that builds itself, grouped by aisle and ready for the store. It started as a replacement for a Weekly Meal Planner and Grocery List spreadsheet.

It works fully offline, with no account, no ads and no analytics. The internet is used for only two things, both optional: fetching a recipe from a link you tap, and syncing between your own devices through a secret gist on your own GitHub account.

There is no app store release. You build it yourself from this repository and install it on your phone, which takes about 15 minutes the first time.

| Plan | Recipes | Recipe | Cook mode | Pantry | Shopping list | Cart | Settings |
|---|---|---|---|---|---|---|---|
| <img src="docs/screenshots/plan.png" width="160" alt="The week plan, with breakfast, lunch and dinner for each day"> | <img src="docs/screenshots/recipes.png" width="160" alt="The recipe list with search and filters"> | <img src="docs/screenshots/recipe.png" width="160" alt="A recipe with its ingredients"> | <img src="docs/screenshots/cook.png" width="160" alt="Cook mode: a recipe's ingredients as a checklist, scaled to the servings"> | <img src="docs/screenshots/pantry.png" width="160" alt="The pantry, grouped by aisle, with an amount and an always-have staple"> | <img src="docs/screenshots/shop.png" width="160" alt="The shopping list grouped by aisle"> | <img src="docs/screenshots/cart.png" width="160" alt="Checked items with prices and the cart subtotal, estimated tax and total"> | <img src="docs/screenshots/settings.png" width="160" alt="Settings with backup and restore"> |

## Features
- **Recipes:** name, category, tags, servings, and ingredients with amounts and units. Search, filter and mark favorites. Add a recipe to the plan from its page.
- **Import:** paste a recipe's text, or share it to the app, and it is split into ingredients and steps for you to check. This works offline. Or give a link: the app fetches that one page, once, and reads the recipe data most recipe sites include.
- **Week plan:** breakfast, lunch and dinner for each day (breakfast can be hidden). A meal can be a recipe with its own servings, a note, leftovers or eating out. Copy a whole week forward.
- **Shopping list:** built from the plan. Amounts are added up across recipes, even when they use different units, and grouped by aisle. Check things off, mark what you already have, add your own items, and share the list as text. Rebuilding after a plan change keeps your check marks.
- **Pantry:** what you keep at home, with amounts or "always have". The list asks only for what's missing. After shopping, checked items can go straight into the pantry, and "Cooked it" on a recipe takes out what you used.
- **Cart:** enter prices as you shop (a total, or a price per lb or kg times the weight). You see the subtotal, an estimated sales tax (6% by default, changeable in Settings) and the estimated total. Prices are remembered for next time.
- **Cook mode:** the screen stays on while you tick off the ingredients, scaled to the servings you're cooking, then go through the steps one at a time, ending with "Cooked it".
- **Units:** US cups and ounces by default, or metric in Settings. Converted amounts round to sensible kitchen sizes (1 cup shows as 235 ml, not 236.59 ml).
- **Backup:** save everything to a JSON file and restore it on another phone (Settings).
- **Sync (optional):** keep two devices in step through one secret gist on your GitHub account. Your data is encrypted with your passphrase on the phone before it's sent, so GitHub only stores scrambled data. Edits made on both devices are combined, not overwritten. See [Sync between devices](#sync-between-devices).
- Light and dark themes, TalkBack labels, and support for large fonts.

## Build and install it

### What you need
- [Android Studio](https://developer.android.com/studio), current stable version. It includes the Java and Android SDK the build uses, so nothing else needs installing.
- An Android phone running Android 8.0 or later, and a USB cable. You can also use the emulator that comes with Android Studio.

### Steps
1. **Get the code.** In Android Studio choose File → New → Project from Version Control and paste this repository's URL. Or from a terminal:
   ```
   git clone https://github.com/Spockledorf/WellProvisioned.git
   ```
   Then open the folder in Android Studio and let the Gradle sync finish.
2. **Turn on USB debugging on the phone.** Settings → About phone → Software information, tap **Build number** seven times, then turn on Developer options → **USB debugging**. Plug the phone in and allow the computer when the phone asks. (Menu names vary a little between phone makers.)
3. **Run it.** Pick your phone in Android Studio's device menu and press Run (the green triangle). The app installs and opens. Later runs install over it and keep your data.
4. **Try it with data:** open Settings from the ⋮ menu and choose "Load sample recipes and week".

To build from a terminal instead, run `./gradlew assembleDebug` (on Windows, `.\gradlew.bat assembleDebug`). The app is then at `app/build/outputs/apk/debug/app-debug.apk`. Install it with `adb install -r app/build/outputs/apk/debug/app-debug.apk`, or copy the file to the phone and open it there.

The steps above make a **debug build**, which is fine for your own phone. To share the app with other people, make a signed release build instead (Build → Generate Signed App Bundle or APK in Android Studio). Keep that keystore safe and never commit it: Android only installs updates that are signed with the same key.

## Make it your own
- **App ID:** the app is installed as `com.spockledorf.wellprovisioned`. If you publish your own version, change `applicationId` in `app/build.gradle.kts` to an ID of your own (for example `com.yourname.wellprovisioned`). It then installs as a separate app. The Kotlin package can stay as it is; to rename it as well, use Refactor → Rename on the package in Android Studio and change `namespace` to match.
- **Name:** `app_name` in `app/src/main/res/values/strings.xml`. All the text the app shows is in that file.
- **Aisles, categories and units:** `seed/reference_data.json`. The app loads it on first run, so reinstall the app, or clear its data, to see changes there.
- **Sample recipes and week:** `seed/sample_recipes.json` and `seed/sample_week.json`, loaded only when you tap "Load sample recipes and week".
- **Defaults:** the sales tax percentage is `DEFAULT_SALES_TAX_PERCENT` in `shared/src/commonMain/kotlin/.../domain/model/Settings.kt`. Units, week start, the meals shown and the theme are set in the app's Settings.
- **Sync's name on GitHub:** the app identifies itself to GitHub as `WellProvisioned-Android` (`USER_AGENT` in `data/sync/GistApi.kt`). Change it if you ship your own version.

## Sync between devices
Optional. With sync off, or with no connection, the app works exactly the same. Each person uses their own GitHub account; nothing goes through a server run by this project.

1. **Make a token** on github.com: Settings → Developer settings → Personal access tokens → Tokens (classic) → Generate new token (classic). Name it (for example "Well Provisioned"), pick an expiry, tick only **gist**, and generate it. Copy it; GitHub shows it only once.
2. **On the first device:** Settings → Sync → "Start syncing from this phone". Paste the token, choose a passphrase of at least 8 characters, and tap Start syncing. The app creates a secret gist and shows its ID; copy it.
3. **On the other device:** Settings → Sync → "Join sync from another device". Paste a token from the same GitHub account (the same token is fine), the gist ID, and the same passphrase. Both devices' data is combined.

A device sends its changes and picks up the other device's when it syncs: when you open the app, when you leave it, or when you tap Sync now. GitHub can't notify a device that something changed, so a device whose app is already open won't see new changes until one of those happens.

When a token expires, make a new one the same way and use Change token on each device. The passphrase can't be recovered: if you lose it, turn sync off on each device (your data stays) and start again with a new one. The token can read and change all your gists, so the app keeps it encrypted on the phone, leaves it out of backups, and uses it only for the sync gist. Delete the token on GitHub to cut off access at any time.

### On an iPhone
There is no native iPhone app; instead, a web app that syncs through the same gist and works offline once opened: https://spockledorf.github.io/WellProvisioned/ (if you fork this repository, enable GitHub Pages with "GitHub Actions" as the source and it publishes your own copy).

1. Open the link in Safari (or Chrome), then Share → **Add to Home Screen**. Open it from the home screen from then on.
2. Sync tab: paste a token, the gist ID from the Android phone, and the same passphrase, then Join.

You can read your recipes there (search, favorites), plan meals (a recipe, a note, leftovers or eating out, with servings) and tick items off the shopping list as you shop. Changes sync to Android a few seconds after you stop, or when you leave the app. The shopping list is still made on Android, and recipes are added and changed there, and the pantry kept, for now. The phone keeps the token in the browser's storage for the site, which can't protect it as well as Android's Keystore; it doesn't keep the passphrase, only a key made from it that the page can't read back. Deleting the site's data in Safari's settings removes both.

How the merge and the encryption work: [docs/SYNC_SPEC.md](docs/SYNC_SPEC.md).

## Develop
Kotlin, Jetpack Compose with Material 3, Room, Hilt, Navigation Compose, DataStore and kotlinx.serialization. Minimum Android version 8.0 (API 26).

Check everything (build, unit tests, lint) before committing:

```
./gradlew assembleDebug testDebugUnitTest lint :shared:allTests :web:allTests
```

The tests run on your computer, with no phone or emulator needed. `:shared:allTests` runs the rules' tests twice, on the JVM and on JavaScript (Gradle downloads Node.js for that), so the web app computes exactly what Android does. In the app, the screens are tested with Compose UI tests under Robolectric, and the database migrations have tests too. GitHub Actions runs the same checks on every push to `main` and on pull requests ([.github/workflows/ci.yml](.github/workflows/ci.yml)).

The rules the code follows are in [CLAUDE.md](CLAUDE.md). For example, `domain/` is plain Kotlin with no Android imports, every database change gets a migration and a test, and the shopping list and sync rules are written as worked examples in `docs/` that the tests check.

| Path | What it is |
|---|---|
| `app/` | The Android app: `data/` (database, files, sync), `ui/` (screens), `di/` (Hilt) |
| `shared/` | The rules (`domain/`): amounts, units, the shopping list, sync merging and steps. Plain Kotlin, built for Android and for the browser, with tests run on both |
| `web/` | The iPhone web app: plain HTML from Kotlin/JS, using `shared/`. Published to GitHub Pages by [.github/workflows/pages.yml](.github/workflows/pages.yml) |
| `seed/` | Units, aisles and categories loaded on first run, plus the sample recipes and week |
| `docs/PLAN.md` | Goals, scope, screens, and milestones with checkboxes |
| `docs/ARCHITECTURE.md` | Package layout, data flow, CI, and the privacy and network rules |
| `docs/DATA_MODEL.md` | Database tables, backup format, migrations |
| `docs/SHOPPING_LIST_SPEC.md` | How amounts are converted and added up, with worked examples that are tests |
| `docs/SYNC_SPEC.md` | How sync merges two devices' data, and the encrypted file format, with worked examples that are tests |
| `docs/SPREADSHEET_ANALYSIS.md` | What the original spreadsheet did and where it fell short (the spreadsheet itself isn't included) |
| `LICENSE`, `NOTICE` | The Apache 2.0 license, and the attribution notice to keep with copies |
| `CLAUDE.md`, `STARTER_PROMPT.md` | This app was built with Claude Code. These are its standing instructions and the prompt the project started from |

## Status
Done: recipes, the week plan, the shopping list, pantry, cart and prices, servings, cook mode, import, units, backup, and sync between Android devices (milestones M0 to M10 in [docs/PLAN.md](docs/PLAN.md)). In progress: M11, an offline web app for iPhone that syncs through the same gist; it shows recipes, plans meals and ticks items off the list.

## License
Apache License 2.0: see [LICENSE](LICENSE). You may use, change and share this app, including in your own projects, as long as you keep the copyright and license notices, keep the [NOTICE](NOTICE) file with any copy you pass on, and mark the files you changed.
