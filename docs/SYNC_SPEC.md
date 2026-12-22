# Sync spec (M10)

How two devices share one data set through a gist. Every numbered example is a unit test (`ThreeWayMergeTest` for the generic rules in `domain/sync`, `SyncMergeTest` for the tables, both in `shared/` `domain/sync` and run on the JVM and JavaScript, so the web app merges exactly as Android does).

## 1. The idea: a three-way merge

The gist holds one encrypted file with the whole data set in the backup format (DATA_MODEL.md). Each device also keeps, privately, a copy of what it last synced: the **base**. A sync compares three versions of every row:

- **base**: what both sides agreed on at this device's last sync (empty on its first sync),
- **local**: this device's data now,
- **remote**: the gist's file now.

A row that changed on one side only takes that side's version. Deletes need no extra bookkeeping: a row that is in the base but missing on one side was deleted there.

## 2. Rules for one row

| base | local | remote | result | example |
|---|---|---|---|---|
| any | X | X | X | 1: both sides agree (including both deleted) |
| B | B | R | R | 2: only the gist changed: take it |
| B | L | B | L | 3: only this device changed: keep it |
| none | L | none | L | 4: added here |
| none | none | R | R | 5: added on the other device |
| B | none | B | none | 6: deleted here, untouched there: deleted |
| B | B | none | none | 7: deleted there, untouched here: deleted |
| B | none | R | R | 8: deleted here, edited there: **the edit is kept** |
| B | L | none | L | 9: edited here, deleted there: **the edit is kept** |
| B or none | L | R | newer | 10: both edited: the newer `updatedAt` wins; 11: a tie or no timestamps: local wins |

"Nothing typed is lost" beats "a delete wins": undoing an unwanted comeback is one more delete, but a lost edit cannot be found again.

## 3. Settings

Week start, meals shown and sales tax sync; each is merged like a row (example 12: changed on one side, that side wins; 13: changed on both, this device wins). Theme and units are per device and never taken from the gist (example 14).

## 4. Recipes merge as a whole

A recipe, its ingredient rows and its tags are one unit (the editor replaces the ingredient rows on every save). If both devices edit the same recipe between syncs, the newer save wins whole (example 15). Ingredient row ids are ignored when comparing, so two saves with the same content are equal (example 16).

## 5. Duplicates

Some things must be unique, and two devices can each add their own before they first sync:

| what | unique by | kept |
|---|---|---|
| ingredients | normalized name | the one in the base, else the smaller id |
| tags | name, any case | the one in the base, else the smaller id |
| plan entries | date, meal, kind, recipe and text (any case): the same thing in the same meal (M12; before, date and meal) | the newer `updatedAt`, then as above |
| pantry items | key | the newer `updatedAt`, then as above |
| shopping lists | (the app keeps one list) | the newer `generatedAt`, then as above |
| shopping items | list and key | the newer `updatedAt`, then as above |

Everything that used a dropped duplicate is repointed to the kept one: recipes and the list use the kept "garlic" (example 17), recipe tags use the kept tag (example 18), leftovers point at the kept plan entry (example 19), different things added to the same meal on two devices are all kept, since a meal holds several items (M12, example 20), while the same thing added on both is kept once (example 20b), and two shopping lists become the newer one, holding the other's items too, joined by key (example 25). Items the other list held for another week stay until the next rebuild of the list removes them (SHOPPING_LIST_SPEC.md section 7: bought and manual items are kept).

## 6. Things that are still used come back

A row deleted on one device but still used by a row on the other comes back, from whichever side still has it: a recipe planned on the other device (example 21), an ingredient in a recipe (example 22), a unit, aisle, category or tag. The one exception is a shopping list: if one device clears the list, items edited on the other go with it (example 23), because a cleared list is meant to be empty.

## 7. First sync

The base is empty, so everything on both sides counts as "added" and the two data sets are combined, duplicates resolved as in section 5 (example 24). Connecting a second phone that already has its own recipes keeps both sets. The sample recipes get the same ids on every phone (made from their names), so loading the samples on both does not double them. Turning sync off forgets the base, so setting it up again later is a first sync too: nothing on either side is lost. Settings that sync (week start, meals shown, sales tax) are taken from the gist on a phone's first sync, since joining means joining the shared setup.

## 8. One sync, step by step

1. Download the gist's file and decrypt it. Wrong passphrase, missing gist, refused token, no connection or a file from a newer app version: stop, change nothing, show why.
2. Merge base, local and remote (sections 2 to 7). The result is checked like a restored backup before use.
3. If the result differs from local: replace local data with it in one transaction, but only if local data has not changed since step 2; if it has, start again from step 2 (at most three times).
4. If the result differs from the gist's file: encrypt and upload it. If another device uploaded in between (the gist's previous version is not the one downloaded), merge that version in and upload again.
5. Save the result as the new base.

Anything else that goes wrong (a full disk, a database error) stops the sync the same way and shows "Sync didn't finish"; the next sync starts over from step 1. A background sync never crashes the app, and with no connection it says nothing.

Nothing is uploaded when nothing changed, so opening the app does not add gist revisions. GitHub keeps every revision, but its answer lists only the newest 30 (checked on a public gist with five years of revisions), so a download stays small however long the history grows. A version downloaded seconds before an upload is always among them.

## 9. The file in the gist

`well-provisioned-sync.json`, JSON:

```json
{
  "format": "well-provisioned-sync",
  "version": 1,
  "kdf": "PBKDF2-HMAC-SHA256",
  "iterations": 600000,
  "salt": "<base64, 16 bytes>",
  "cipher": "AES-256-GCM",
  "nonce": "<base64, 12 bytes>",
  "compression": "gzip",
  "ciphertext": "<base64: AES-GCM of gzip(UTF-8 backup JSON), tag appended>"
}
```

- Key: PBKDF2-HMAC-SHA256(passphrase as UTF-8, salt, iterations, 256 bits). The salt is made once, when the gist is created, and kept; the nonce is new for every upload.
- Associated data: the ASCII bytes `well-provisioned-sync/1`, so the header cannot be swapped onto another file.
- A wrong passphrase fails the GCM tag check: "wrong passphrase", nothing changed.
- The web app (M11) reads and writes the same format with the Web Crypto API and `CompressionStream` (`web/.../WebCrypto.kt`), and runs the same steps (`GistSync` in `shared/`). Two fixed files prove the two agree: one made with Web Crypto, which Android's `SyncCryptoTest` opens, and one made by Android's `SyncCrypto`, which the web app's `WebCryptoTest` opens.
- The web app keeps no passphrase: on joining it derives the key from the passphrase and the gist's salt, and keeps that key (a non-extractable Web Crypto key) with the salt and round count. A file sealed with another salt (the gist was made again) needs the passphrase again ("set sync up again").
- The web app syncs on opening and on coming back to it (at most every 10 seconds), and after a change: 4 seconds after the last tap, or at once when it is left with a change not yet synced. Its changes set `updatedAt` as Android's do, so the merge treats them alike.
- Neither app checks the gist while it stays open on screen: changes from the other device show on opening or coming back to the app, after a change, or on Sync now. A check every 30 seconds while open was offered and declined by the user (2026-12-18).
