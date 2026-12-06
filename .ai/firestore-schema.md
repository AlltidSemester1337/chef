# Firestore Schema

Live data model of the app. It replaced the Firebase Realtime Database in the RTDB → Firestore migration (CHE-50, "Fas 0"); the RTDB was emptied and closed on 2026-10-08. `.ai/database-schema.md` describes the old RTDB schema and is only needed for the migration tooling and old backups.

## Database

| Setting | Value | Why |
|---|---|---|
| Project | `idyllic-bloom-425307-r6` | |
| Database ID | `(default)` | Free tier only applies to `(default)` |
| Edition / mode | Standard edition, Native mode | |
| Location | `europe-north2` (Stockholm, regional) | Users are mostly in Sweden: lowest latency and data stays in Sweden. Same price class as `europe-north1`; multi-region (`eur3`) not worth ~2× price at this scale. Cloud Run is available here too, so the backend can be co-located. **Cannot be changed after creation.** |

Sizing assumption: ≤ 100 concurrent users, read-heavy, writes may be slightly slower. Expected cost: within the free tier (50k reads / 20k writes / 20k deletes per day, 1 GiB).

## Conventions

- **Document IDs:** every migrated document keeps its RTDB key (push ID / UID / recipe ID) as its document ID, so existing links and references keep working. New documents use Firestore auto-IDs.
- **No ordering by ID.** RTDB push IDs are chronological; Firestore auto-IDs are random. Anything that needs ordering has an explicit Timestamp field and is sorted on it (server-side `orderBy`, or client-side to avoid composite indexes). During migration the timestamp is decoded from the push ID (first 8 chars = milliseconds since epoch, base-64 with the alphabet `-0-9A-Z_a-z`) when no timestamp field exists.
- **Timestamps:** all time fields are Firestore `Timestamp` (not ISO strings). The app writes client time (converted from its ISO strings via `FirestoreTime`). Migration parses the existing mixed ISO formats (`…+00:00` with microseconds from Python, `…Z` from Kotlin).
- **Field names** are unchanged from RTDB (incl. snake_case collection names) to minimise model churn.
- **Quantities stay strings** (`"1/2"`, `"1 (400g)"`, `"250-300"`); parsing is the consumer's job (e.g. the backend's shopping list).
- **Embedded `id`:** `recipes` and `lists` keep the duplicated `id` field in the document data (as today). Do not combine this with `@DocumentId` on the same property — the Android SDK throws on read when both exist.

## Tree

```
recipes/{recipeId}
└── variants/{variantId}
recipe_of_the_month/{pushId}
video_generation_history/{recipeId}
users/{uid}
├── chat_history/{messageId}
├── liked_messages/{messageId}
└── lists/{listId}
```

---

## `recipes/{recipeId}`

```
Recipe {
  id:                  string           // == document ID
  uid:                 string?          // owner UID; ABSENT = orphaned (owner "removed" it via removeRecipeUid). Never null: Android's Recipe.uid is non-null, so toObject() would throw
  title:               string
  summary:             string           // may be ""
  difficulty:          "EASY" | "MEDIUM"
  cookingTime:         string           // human-readable, may be ""
  prepTime:            string           // may be ""
  servings:            string
  imageUrl:            string           // Firebase Storage HTTPS URL; image generated and uploaded by chef-backend (POST /v1/images/recipe)
  videoUrl:            string?          // set by rotw-job when featured
  isFavourite:         boolean          // true = visible in community view
  copyId:              string?          // set when this recipe is a copy of another user's recipe (source recipe ID)
  tipsAndTricks:       string           // may be ""
  tags:                string[]         // lowercase; see tag categories in database-schema.md
  ingredients:         { name: string, quantity: string, unit: string }[]
  instructions:        string[]
  nutrientsPerServing: { name: string, quantity: string, unit: string }[]
  updatedAt:           Timestamp
}
```

Queries:
- My recipes: `where uid == <uid>`
- All recipes (`loadAllRecipes`, used by home + collection): whole collection, filtered client-side. Narrow to `where isFavourite == true` if read volume ever matters.
- By tag: `where tags array-contains <tag>` (max one `array-contains` per query).
- Single recipe: `doc(recipeId)`.

Sorting is done client-side, newest `updatedAt` first (the collection is small). No composite indexes needed.

### `recipes/{recipeId}/variants/{variantId}`

Was `recipe_variants/{recipeId}/{variantId}` in RTDB. No owner field — ownership is the parent recipe's `uid`.

```
RecipeVariant {
  id:                  string        // == document ID
  label:               string
  createdAt:           Timestamp
  isPinned:            boolean
  title:               string
  summary:             string
  servings:            string?
  prepTime:            string?
  cookingTime:         string?
  nutrientsPerServing: Nutrient[]?
  ingredients:         Ingredient[]
  difficulty:          "EASY" | "MEDIUM"?
  instructions:        string[]
  tipsAndTricks:       string?
}
```

Deleting a recipe does **not** delete its `variants` subcollection (same orphaning behaviour as in the old RTDB). A collection-group query on `variants` is available to the backend.

---

## `recipe_of_the_month/{pushId}`

Written only by `rotw-job` (Admin SDK, `backend/rotw-job/.../FirebaseAdminService.kt`; needs `roles/datastore.user`). The job picks a *random* not-yet-featured favourite; the app shows the *latest* record.

```
RecipeOfTheMonth {
  recipeId:    string
  recipeTitle: string
  videoUrl:    string
  monthOf:     string      // "YYYY-MM"
  createdAt:   Timestamp
}
```

Latest: `orderBy createdAt desc, limit 1`.

## `video_generation_history/{recipeId}`

Written only by `rotw-job`. Existence of the document = recipe has been featured. Never deleted.

```
{ selectedAt: Timestamp | null }   // null for entries migrated from RTDB (it only stored `true`)
```

---

## `users/{uid}`

One document per user. Single-object data lives as map fields on this document (one read on load).

```
User {
  betaInteractionCount: number                 // absent = 0; server-owned: chef-backend increments it in a transaction (Admin SDK) for counted AI purposes; clients may not change it (rules)
  preferences: {                               // absent until first detected
    summary:   string
    updatedAt: Timestamp
  }?
  cooking_resources: {                         // absent until first fetched; app-side 7-day cache of POST /v1/cooking-resources
    resources: { title: string, url: string, type: string, description: string }[]
    updatedAt: Timestamp
  }?
}
```

### `users/{uid}/chat_history/{messageId}`

```
ChatMessage {
  role:      "user" | "model"
  parts:     { text: string }[]
  createdAt: Timestamp          // NEW — required for ordering; migrated from push-ID timestamp
}
```

Last 20: `orderBy createdAt, limitToLast 20`.

### `users/{uid}/liked_messages/{messageId}`

```
LikedMessage {
  text:    string
  likedAt: Timestamp
}
```

### `users/{uid}/lists/{listId}`

```
RecipeList {
  id:        string      // == document ID
  name:      string
  recipeIds: string[]    // ordered; add/remove with arrayUnion / arrayRemove (atomic, no read-modify-write)
  createdAt: Timestamp   // storage-only (not on the Kotlin model); lists are shown in creation order. Migrated from push-ID time
}
```

---

## Security semantics (implemented in `firestore.rules`, pass 2)

| Path | Read | Write |
|---|---|---|
| `recipes/{id}` | any signed-in user | create: `uid` must be the caller, document ID format checked, document validated (see below); update: only current owner, `uid`/`videoUrl` unchanged, `id` present, validated; owner may orphan by deleting only `uid`; delete: owner or admin (`admin` custom claim) |
| `recipes/{id}/variants/{v}` | any signed-in user | create: parent recipe's owner (`get()` on parent), validated; update: owner, `isPinned` only; delete: owner or admin |
| `recipe_of_the_month`, `video_generation_history` | public | nobody (Admin SDK bypasses rules) |
| `users/{uid}` and subcollections | owner only | owner only; `betaInteractionCount` must stay unchanged (server-owned); user doc may not be deleted |

### Recipe and variant validation (CHE-56)

The rules are the API for recipe writes, so they validate the document shape:

- `keys().hasOnly([...])` — exactly the fields of the models above; `hasAll` on create for `id, uid, title, summary, ingredients, instructions, isFavourite, tags, updatedAt` (variants: `id, label, createdAt, title, ingredients, instructions`). Updates don't require presence because older documents lack some optional fields.
- Types and sizes: `id` == document ID; title ≤ 200 (non-empty on create), summary ≤ 2000, servings/prepTime/cookingTime ≤ 100, tipsAndTricks ≤ 5000, copyId ≤ 128; ingredients/instructions ≤ 100, nutrientsPerServing ≤ 50, tags ≤ 30 elements; difficulty `EASY|MEDIUM|HARD|null`; `updatedAt`/`createdAt` timestamps. Optional fields may be absent or `null` (the Android SDK writes `null` for unset properties).
- Lists may not contain `null` elements (`!(null in v)`, CHE-75). Firestore's Android mapper turns a null element into a null entry even in a `List<String>` without throwing, so one such document crashed the Community search for every user.
- List element *types* are not checked (rules cannot iterate, and `join()` stringifies anything). A wrongly typed element makes the mapper throw, and `RecipeRepositoryImpl`/`RecipeVariantRepositoryImpl` skip documents that fail to deserialize instead of failing the whole list.
- The app normalises what it reads (`normalizedFromFirestore`): `id` comes from the document ID and null list elements are dropped, so older documents written before the rule are safe too.
- Recipe document IDs must match `^[A-Za-z0-9_-]{1,64}$` on create (Firestore auto-IDs and migrated RTDB push IDs). `id` is required on update (create already requires it).
- `updatedAt` may be at most one day ahead of `request.time`, on create and whenever an update changes it, so a recipe cannot be pinned to the top of the newest-first Community list. The day of slack covers client clock skew (the app writes client time).
- `imageUrl`: new values must point at `recipes/{uuid}.jpg` in the default bucket (Firebase download-URL form or `storage.googleapis.com` form). Since 4.3.0 only chef-backend uploads images (Admin SDK); `storage.rules` denies all client writes. Unchanged values are always accepted on update (older documents use other formats).
- `videoUrl`: `null` on create and unchanged on update — set only by rotw-job (Admin SDK).

## Indexes

Only Firestore's automatic single-field indexes are used. They cover every query above (`uid ==`, `isFavourite ==`, `tags array-contains`, `orderBy createdAt`). No composite indexes and no index exemptions are configured.

Both can be added later without downtime or data migration (Firestore backfills the index in the background). Add a composite index only when a query filters on one field and sorts on another server-side; add exemptions for large unqueried fields (`instructions`, `chat_history.parts`) only if index storage/write cost ever becomes noticeable.

## Future optimisation: realtime listeners

Today every screen does one-shot reads (`get()`), and the collection screen reloads the full `recipes` collection each time it is re-entered (`CollectionViewModel.onCollectionShown`). At ~70 recipes that is ~70 billed reads per visit — fine within the free tier (50k reads/day ≈ 700 visits/day; beyond that ~0.6 SEK per 100k reads).

When to switch: if the recipe count or traffic grows enough that the reloads show up in the bill or the reads feel slow.

How: replace the reload with a Firestore snapshot listener (`addSnapshotListener`, exposed as a Kotlin `Flow<List<Recipe>>` via `callbackFlow`) collected in the ViewModel while the screen is visible.
- After the initial load only **changed** documents are billed, and a listener re-attached within 30 minutes is served from the local cache plus deltas.
- New/changed recipes (e.g. saved from chat or by other users) appear without any reload logic.
- Cost of the change: `RecipeRepository` gets a `Flow`-returning method (interface change), the fakes in unit tests need a flow implementation, and the listener must be removed when the screen/ViewModel goes away (`awaitClose { registration.remove() }`).
- Best candidates: the collection (`recipes`) and chat history. Leave rarely-changing data (preferences, cooking resources, recipe of the month) on one-shot reads.

## Reserved for the backend / MCP server (not part of Fas 0)

- `search_recipes` — tag/flag filters first. Firestore has no full-text search. Ingredient search needs a derived, normalised field (e.g. `ingredientNames: string[]`) because `array-contains` on `ingredients` only matches an entire `{name, quantity, unit}` object.
- Vector search — optional `embedding: Vector` on `recipes` + vector index, queried with `findNearest`. Adds ~4–12 kB per recipe read; decide placement when the backend is built.
- `plan_week` — `users/{uid}/meal_plans/{isoWeek}` (e.g. `2026-W41`); deterministic ID makes re-runs idempotent.
- `generate_shopping_list` — `users/{uid}/shopping_lists/{isoWeek}`.
- Beta quota — done in 4.2: chef-backend checks and increments `betaInteractionCount` server-side (`POST /v1/ai/complete`), and the rules deny client writes to it.
