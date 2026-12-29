// Security rule tests for ../firestore.rules against the Firestore emulator (CHE-50).
// Run: npm test  (starts the emulator via `firebase emulators:exec`)
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { after, before, beforeEach, describe, it } from 'node:test';
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment
} from '@firebase/rules-unit-testing';
import {
  collection,
  deleteDoc,
  deleteField,
  doc,
  getDoc,
  getDocs,
  increment,
  limit,
  orderBy,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  Timestamp,
  startAfter,
  updateDoc,
  where,
  writeBatch
} from 'firebase/firestore';

const ALICE = 'alice';
const BOB = 'bob';

let env;

const db = (uid) => (uid ? env.authenticatedContext(uid) : env.unauthenticatedContext()).firestore();

const seed = (path, data) =>
  env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), path), data));

before(async () => {
  env = await initializeTestEnvironment({
    // "demo-" prefix: the emulator never talks to a real project.
    projectId: 'demo-chef',
    firestore: { rules: readFileSync(new URL('../../firestore.rules', import.meta.url), 'utf8') }
  });
});

beforeEach(() => env.clearFirestore());

after(() => env.cleanup());

const BUCKET = 'idyllic-bloom-425307-r6.firebasestorage.app';
const EU_BUCKET = 'chef-recipe-media-eu';
const UUID = '0b7d8a3e-5c1f-4e2a-9d6b-1f2e3d4c5b6a';
const IMAGE_URL = `https://firebasestorage.googleapis.com/v0/b/${BUCKET}/o/recipes%2F${UUID}.jpg?alt=media`;

// Mirrors what the Android app writes for a new recipe (RecipeRepositoryImpl.saveRecipe):
// every Kotlin property is present, unset ones as null.
const recipe = (uid, extra = {}) => ({
  id: 'r1',
  uid,
  title: 'Soppa',
  summary: 'En god soppa',
  servings: '4',
  prepTime: '10 min',
  cookingTime: '30 min',
  nutrientsPerServing: [{ name: 'Calories', quantity: '300', unit: 'kcal' }],
  ingredients: [{ name: 'Morot', quantity: '2', unit: 'st' }],
  difficulty: 'EASY',
  instructions: ['Koka', 'Mixa'],
  tipsAndTricks: null,
  imageUrl: IMAGE_URL,
  videoUrl: null,
  isFavourite: true,
  copyId: null,
  tags: ['vegetarian'],
  updatedAt: Timestamp.fromMillis(1_760_000_000_000),
  ...extra
});

const item = (extra = {}) => ({ name: 'x', quantity: '1', unit: 'g', ...extra });
const listOf = (n, element) => Array.from({ length: n }, () => element);

// Every field at its limit. The rules engine evaluates at most 1000 expressions per request, and a
// full document is what costs the most.
const fullContent = {
  title: 'x'.repeat(200),
  summary: 'x'.repeat(2000),
  servings: 'x'.repeat(100),
  prepTime: 'x'.repeat(100),
  cookingTime: 'x'.repeat(100),
  tipsAndTricks: 'x'.repeat(5000),
  ingredients: listOf(40, item({ name: 'x'.repeat(298) })),
  nutrientsPerServing: listOf(10, item({ name: 'x'.repeat(298) })),
  instructions: listOf(50, 'x'.repeat(200)),
  aiGenerated: true,
  aiModel: 'x'.repeat(100)
};
const fullRecipe = { ...fullContent, copyId: 'x'.repeat(128), tags: listOf(30, 'x'.repeat(33)) };

// Lists that are too long, too large or wrongly shaped, for recipes and variants alike.
const badLists = [
  ['51 items', { ingredients: listOf(51, item()), nutrientsPerServing: [] }],
  ['51 items in both lists', { ingredients: listOf(41, item()), nutrientsPerServing: listOf(10, item()) }],
  ['large first item', { ingredients: [item({ name: 'x'.repeat(3001) })] }],
  ['large last item', { ingredients: [...listOf(49, item()), item({ unit: 'x'.repeat(3001) })], nutrientsPerServing: [] }],
  ['large nutrient', { nutrientsPerServing: [item({ quantity: 'x'.repeat(3001) })] }],
  ['many keys', { ingredients: [Object.fromEntries(listOf(40, '').map((v, i) => [`k${i}`, v]))] }],
  ['map in item', { ingredients: [item({ name: { a: 'x' } })] }],
  ['list in item', { ingredients: [item({ name: ['x'] })] }],
  ['text as item', { ingredients: ['Morot'] }],
  ['null item', { ingredients: [item(), null] }],
  ['map as list', { ingredients: { a: item() } }],
  ['51 instructions', { instructions: listOf(51, 'x') }],
  ['large instruction', { instructions: ['x'.repeat(10001)] }],
  ['map as instruction', { instructions: [{ a: 'x' }] }]
];

const ADMIN = 'admin';
const adminDb = () => env.authenticatedContext(ADMIN, { admin: true }).firestore();

describe('recipes', () => {
  const create = (uid, extra) => setDoc(doc(db(uid), 'recipes/r1'), recipe(uid, extra));
  const createAs = (uid, data) => setDoc(doc(db(uid), 'recipes/r1'), data);

  describe('read', () => {
    beforeEach(() => seed('recipes/r1', recipe(ALICE)));
    it('denies unauthenticated read', () => assertFails(getDoc(doc(db(), 'recipes/r1'))));
    it("allows any signed-in user to read others' recipes", () =>
      assertSucceeds(getDoc(doc(db(BOB), 'recipes/r1'))));
  });

  describe('create', () => {
    it('allows the app-shaped recipe with own uid', () => assertSucceeds(create(BOB)));
    // CHE-97: both buckets, in both URL forms, while images move to the EU.
    for (const [name, bucket] of [['old', BUCKET], ['EU', EU_BUCKET]]) {
      it(`allows an image in the ${name} bucket in both URL forms`, async () => {
        await assertSucceeds(create(BOB, {
          imageUrl: `https://firebasestorage.googleapis.com/v0/b/${bucket}/o/recipes%2F${UUID}.jpg?alt=media`
        }));
        await seed('recipes/r1', recipe(ALICE));
        await assertSucceeds(
          updateDoc(doc(db(ALICE), 'recipes/r1'), { imageUrl: `https://storage.googleapis.com/${bucket}/recipes/${UUID}.jpg` }));
      });
    }

    it('allows a recipe without image (generation failed)', () => assertSucceeds(create(BOB, { imageUrl: null })));
    it('allows the plain GCS form of the image URL', () =>
      assertSucceeds(create(BOB, { imageUrl: `https://storage.googleapis.com/${BUCKET}/recipes/${UUID}.jpg` })));
    it('allows difficulty HARD and null', async () => {
      await assertSucceeds(create(BOB, { difficulty: 'HARD' }));
      await env.clearFirestore();
      await assertSucceeds(create(BOB, { difficulty: null }));
    });
    it('allows the origin fields: set, null and absent', async () => {
      for (const origin of [
        { aiGenerated: true, aiModel: 'vendor/some-model' },
        { aiGenerated: true, aiModel: null },
        { aiGenerated: false },
        { aiGenerated: null, aiModel: null },
        {}
      ]) {
        await env.clearFirestore();
        await assertSucceeds(create(BOB, origin), JSON.stringify(origin));
      }
    });
    it('allows omitting optional fields', () => {
      const { servings, prepTime, cookingTime, nutrientsPerServing, difficulty, tipsAndTricks, imageUrl, videoUrl, copyId, ...minimal } =
        recipe(BOB);
      return assertSucceeds(createAs(BOB, minimal));
    });

    it('denies unauthenticated create', () => assertFails(createAs(null, recipe(BOB))));
    it("denies create with someone else's uid", () => assertFails(create(BOB, { uid: ALICE })));
    it('denies create without owner (null or absent uid)', async () => {
      await assertFails(create(BOB, { uid: null }));
      const { uid, ...orphan } = recipe(BOB);
      await assertFails(createAs(BOB, orphan));
    });
    it('denies id different from the document ID', () => assertFails(create(BOB, { id: 'other' })));
    it('denies unknown fields', () => assertFails(create(BOB, { isAdmin: true })));
    for (const key of ['title', 'summary', 'ingredients', 'instructions', 'isFavourite', 'tags', 'updatedAt']) {
      it(`denies missing required field ${key}`, () => {
        const { [key]: _, ...rest } = recipe(BOB);
        return assertFails(createAs(BOB, rest));
      });
    }
    it('denies empty title', () => assertFails(create(BOB, { title: '' })));

    it('denies wrong field types', async () => {
      const wrong = {
        title: 42,
        summary: ['x'],
        servings: 4,
        prepTime: true,
        cookingTime: { min: 30 },
        tipsAndTricks: ['tip'],
        copyId: 1,
        ingredients: 'Morot',
        instructions: 'Koka',
        nutrientsPerServing: 'many',
        tags: 'vegan',
        difficulty: 'IMPOSSIBLE',
        isFavourite: 'yes',
        aiGenerated: 'true',
        aiModel: ['some-model'],
        updatedAt: '2026-10-25T10:00:00Z'
      };
      for (const [key, value] of Object.entries(wrong)) {
        await assertFails(create(BOB, { [key]: value }), `${key} = ${JSON.stringify(value)}`);
      }
    });

    // F1 (security scan 2026-11-25): a null element became a null entry in the app's List<String>
    // and crashed the Community search for every user.
    it('denies null elements in lists', async () => {
      const withNull = {
        tags: ['vegan', null],
        instructions: [null],
        ingredients: [{ name: 'Morot', quantity: '2', unit: 'st' }, null],
        nutrientsPerServing: [null]
      };
      for (const [key, value] of Object.entries(withNull)) {
        await assertFails(create(BOB, { [key]: value }), key);
      }
    });
    it('allows empty lists', () => assertSucceeds(create(BOB, { tags: [], instructions: [], ingredients: [] })));

    // F3: document IDs ended up in the app's list keys; only the ID shapes the app and migration produce.
    it('allows Firestore auto-IDs and RTDB push IDs as recipe IDs', async () => {
      for (const id of ['AbCdEfGhIjKlMnOpQr12', '-OBx_3kL9zQwErTyUiOp']) {
        await assertSucceeds(setDoc(doc(db(BOB), `recipes/${id}`), recipe(BOB, { id })), id);
      }
    });
    it('denies recipe IDs with other characters', async () => {
      for (const id of ['a, b', 'a.b', 'ä', 'x'.repeat(65)]) {
        await assertFails(setDoc(doc(db(BOB), `recipes/${id}`), recipe(BOB, { id })), id);
      }
    });
    it('denies an updatedAt more than a day in the future (pins the recipe to the top)', () =>
      assertFails(create(BOB, { updatedAt: Timestamp.fromMillis(Date.now() + 2 * 86_400_000) })));
    it('allows an updatedAt slightly ahead (client clock skew)', () =>
      assertSucceeds(create(BOB, { updatedAt: Timestamp.fromMillis(Date.now() + 3_600_000) })));

    it('denies oversized fields', async () => {
      const long = (n) => 'x'.repeat(n);
      const many = (n) => Array.from({ length: n }, () => 'x');
      const oversized = {
        title: long(201),
        summary: long(2001),
        servings: long(101),
        prepTime: long(101),
        cookingTime: long(101),
        tipsAndTricks: long(5001),
        copyId: long(129),
        aiModel: long(101),
        tags: many(31)
      };
      for (const [key, value] of Object.entries(oversized)) {
        await assertFails(create(BOB, { [key]: value }), key);
      }
    });
    it('denies lists that are too large or wrongly shaped', async () => {
      for (const [name, extra] of badLists) await assertFails(create(BOB, extra), name);
      await assertFails(create(BOB, { tags: ['x'.repeat(1001)] }), 'large tag');
    });
    it('allows a recipe with every field at its limit', () => assertSucceeds(create(BOB, fullRecipe)));
    it('allows an update with every field at its limit', async () => {
      await seed('recipes/r1', recipe(BOB, fullRecipe));
      await assertSucceeds(create(BOB, {
        ...fullRecipe,
        isFavourite: false,
        imageUrl: IMAGE_URL.replace('0b7d8a3e', '1b7d8a3e'),
        updatedAt: Timestamp.fromMillis(1_760_000_100_000)
      }));
    });
    it('allows null values in items, and empty or missing lists', async () => {
      await assertSucceeds(create(ALICE, { ingredients: [item({ quantity: null, unit: null })], nutrientsPerServing: null }));
      await env.clearFirestore();
      await assertSucceeds(create(ALICE, { ingredients: [], nutrientsPerServing: [], instructions: [], tags: [] }));
    });
    it('denies a client-set videoUrl', () =>
      assertFails(create(BOB, { videoUrl: `https://storage.googleapis.com/${BUCKET}/videos/x.mp4` })));
    it('denies image URLs outside our recipe image path', async () => {
      const bad = [
        'https://evil.example/recipes%2F' + UUID + '.jpg?alt=media',
        `https://firebasestorage.googleapis.com/v0/b/other-project.firebasestorage.app/o/recipes%2F${UUID}.jpg?alt=media`,
        `https://firebasestorage.googleapis.com/v0/b/${BUCKET}/o/videos%2F${UUID}.jpg?alt=media`,
        `https://firebasestorage.googleapis.com/v0/b/${BUCKET}/o/recipes%2F${UUID}.png?alt=media`,
        `https://firebasestorage.googleapis.com/v0/b/${BUCKET}/o/recipes%2F..%2F${UUID}.jpg?alt=media`,
        `${IMAGE_URL}&token=abc`,
        // Look-alikes of the EU bucket, and the same strictness for paths in it.
        `https://storage.googleapis.com/${EU_BUCKET}-x/recipes/${UUID}.jpg`,
        `https://storage.googleapis.com/x-${EU_BUCKET}/recipes/${UUID}.jpg`,
        `https://firebasestorage.googleapis.com/v0/b/${EU_BUCKET}.firebasestorage.app/o/recipes%2F${UUID}.jpg?alt=media`,
        `https://firebasestorage.googleapis.com/v0/b/${EU_BUCKET}/o/videos%2F${UUID}.jpg?alt=media`,
        `https://storage.googleapis.com/${EU_BUCKET}/videos/${UUID}.jpg`,
        `https://storage.googleapis.com/${EU_BUCKET}/recipes/1739388695424/sample_0.jpg`,
        `http://storage.googleapis.com/${BUCKET}/recipes/${UUID}.jpg`,
        `https://storage.googleapis.com/${BUCKET}/recipes/1739388695424/sample_0.jpg`,
        '',
        42
      ];
      for (const imageUrl of bad) {
        await assertFails(create(BOB, { imageUrl }), String(imageUrl));
      }
    });
  });

  describe('update', () => {
    beforeEach(() => seed('recipes/r1', recipe(ALICE)));
    const update = (uid, data) => updateDoc(doc(db(uid), 'recipes/r1'), data);

    it('allows owner update', () => assertSucceeds(update(ALICE, { title: 'Gryta' })));
    it('allows owner re-saving the whole recipe (set on an existing id)', () =>
      assertSucceeds(setDoc(doc(db(ALICE), 'recipes/r1'), recipe(ALICE, { isFavourite: false }))));
    it('denies non-owner update', () => assertFails(update(BOB, { title: 'Gryta' })));
    it('denies invalid values on update', async () => {
      await assertFails(update(ALICE, { title: 42 }));
      await assertFails(update(ALICE, { tags: 'x' }));
      await assertFails(update(ALICE, { extra: 1 }));
      await assertFails(update(ALICE, { id: 'other' }));
      await assertFails(update(ALICE, { imageUrl: 'https://evil.example/x.jpg' }));
    });
    it('denies null list elements on update', async () => {
      await assertFails(update(ALICE, { tags: ['vegan', null] }));
      await assertFails(update(ALICE, { instructions: [null] }));
      await assertFails(update(ALICE, { ingredients: [null] }));
    });
    it('denies dropping the id field', async () => {
      await assertFails(update(ALICE, { id: deleteField() }));
      await assertFails(update(ALICE, { id: null }));
      const { id, ...withoutId } = recipe(ALICE);
      await assertFails(setDoc(doc(db(ALICE), 'recipes/r1'), withoutId));
    });
    it('denies moving updatedAt more than a day into the future', async () => {
      await assertFails(update(ALICE, { updatedAt: Timestamp.fromMillis(Date.now() + 2 * 86_400_000) }));
      await assertSucceeds(update(ALICE, { updatedAt: Timestamp.now() }));
    });
    it('allows other changes to a document that already has a future updatedAt', async () => {
      await seed('recipes/r1', recipe(ALICE, { updatedAt: Timestamp.fromMillis(Date.now() + 365 * 86_400_000) }));
      await assertSucceeds(update(ALICE, { title: 'Gryta' }));
    });
    it('allows replacing the image with a valid URL or clearing it', async () => {
      const other = IMAGE_URL.replace(UUID, '11111111-2222-3333-4444-555555555555');
      await assertSucceeds(update(ALICE, { imageUrl: other }));
      await assertSucceeds(update(ALICE, { imageUrl: null }));
    });
    it('denies the owner changing videoUrl', async () => {
      await assertFails(update(ALICE, { videoUrl: 'https://evil.example/v.mp4' }));
      await seed('recipes/r1', recipe(ALICE, { videoUrl: 'https://storage.googleapis.com/b/videos/v.mp4' }));
      await assertFails(update(ALICE, { videoUrl: null }));
      await assertSucceeds(update(ALICE, { title: 'Gryta' })); // unchanged videoUrl is fine
    });

    describe('the AI origin mark', () => {
      const ORIGIN = { aiGenerated: true, aiModel: 'vendor/some-model' };
      beforeEach(() => seed('recipes/r1', recipe(ALICE, ORIGIN)));

      it('denies the owner removing or changing it', async () => {
        await assertFails(update(ALICE, { aiGenerated: false }));
        await assertFails(update(ALICE, { aiGenerated: null }));
        await assertFails(update(ALICE, { aiGenerated: deleteField() }));
        await assertFails(update(ALICE, { aiModel: 'vendor/other' }));
        await assertFails(update(ALICE, { aiModel: deleteField() }));
        await assertFails(setDoc(doc(db(ALICE), 'recipes/r1'), recipe(ALICE)));
      });
      it('allows other edits, re-saving with the mark, and orphaning', async () => {
        await assertSucceeds(update(ALICE, { title: 'Gryta' }));
        await assertSucceeds(setDoc(doc(db(ALICE), 'recipes/r1'), recipe(ALICE, { ...ORIGIN, isFavourite: false })));
        await assertSucceeds(update(ALICE, { uid: deleteField() }));
      });
      it('allows adding it to a recipe of unknown origin', async () => {
        await seed('recipes/r1', recipe(ALICE));
        await assertSucceeds(update(ALICE, ORIGIN));
      });
    });

    it('allows owner to orphan by deleting the uid field', () =>
      assertSucceeds(update(ALICE, { uid: deleteField() })));
    it('denies orphaning by setting uid to null (Recipe.uid is non-null in the app)', () =>
      assertFails(update(ALICE, { uid: null })));
    it('denies orphaning combined with other changes', () =>
      assertFails(update(ALICE, { uid: deleteField(), title: 'x' })));
    it('denies owner transferring to another uid', () => assertFails(update(ALICE, { uid: BOB })));
    it('denies everyone writing an orphaned recipe', async () => {
      const { uid, ...orphan } = recipe(ALICE);
      await seed('recipes/orphan', { ...orphan, id: 'orphan' });
      await assertFails(updateDoc(doc(db(ALICE), 'recipes/orphan'), { title: 'x' }));
      await assertFails(updateDoc(doc(db(BOB), 'recipes/orphan'), { uid: BOB }));
      await assertFails(updateDoc(doc(adminDb(), 'recipes/orphan'), { title: 'x' }));
    });

    it('accepts legacy documents: older image URL formats and missing optional fields', async () => {
      const { instructions, prepTime, tipsAndTricks, nutrientsPerServing, videoUrl, copyId, ...legacy } = recipe(ALICE, {
        imageUrl: `https://storage.googleapis.com/${BUCKET}/recipes/1739388695424/sample_0.jpg`
      });
      await seed('recipes/r1', legacy);
      await assertSucceeds(update(ALICE, { isFavourite: false }));
      await assertSucceeds(update(ALICE, { uid: deleteField() }));
    });
  });

  describe('delete', () => {
    beforeEach(() => seed('recipes/r1', recipe(ALICE)));
    it('allows owner delete', () => assertSucceeds(deleteDoc(doc(db(ALICE), 'recipes/r1'))));
    it('denies non-owner delete', () => assertFails(deleteDoc(doc(db(BOB), 'recipes/r1'))));
    it('allows admin to delete any recipe, including orphans', async () => {
      const { uid, ...orphan } = recipe(ALICE);
      await seed('recipes/orphan', { ...orphan, id: 'orphan' });
      await assertSucceeds(deleteDoc(doc(adminDb(), 'recipes/orphan')));
      await assertSucceeds(deleteDoc(doc(adminDb(), 'recipes/r1')));
    });
    it('denies a non-admin claim value', () =>
      assertFails(deleteDoc(doc(env.authenticatedContext(BOB, { admin: 'true' }).firestore(), 'recipes/r1'))));
  });
});

// Mirrors RecipeVariantRepositoryImpl.saveVariant.
const variant = (id, extra = {}) => ({
  id,
  label: 'Vegansk',
  createdAt: Timestamp.fromMillis(1_760_000_000_000),
  isPinned: false,
  title: 'Soppa',
  summary: 'En god soppa',
  servings: '4',
  prepTime: null,
  cookingTime: '30 min',
  nutrientsPerServing: null,
  ingredients: [{ name: 'Morot', quantity: '2', unit: 'st' }],
  difficulty: 'EASY',
  instructions: ['Koka'],
  tipsAndTricks: null,
  ...extra
});

// The queries are the ones the app sends (RecipeRepositoryImpl).
describe('listing recipes', () => {
  const list = (uid, ...constraints) => getDocs(query(collection(db(uid), 'recipes'), ...constraints));
  const shared = where('isFavourite', '==', true);
  const newest = orderBy('updatedAt', 'desc');
  const ids = (snapshot) => snapshot.docs.map((d) => d.id);

  beforeEach(async () => {
    const at = (n) => Timestamp.fromMillis(1_760_000_000_000 + n);
    await seed('recipes/shared1', recipe(ALICE, { id: 'shared1', updatedAt: at(3) }));
    await seed('recipes/shared2', recipe(ALICE, { id: 'shared2', updatedAt: at(2) }));
    await seed('recipes/private', recipe(ALICE, { id: 'private', isFavourite: false, updatedAt: at(1) }));
  });

  it('allows pages of shared recipes', async () => {
    const first = await assertSucceeds(list(BOB, shared, newest, limit(1)));
    assert.deepEqual(ids(first), ['shared1']);
    const next = await assertSucceeds(list(BOB, shared, newest, startAfter(first.docs[0]), limit(1)));
    assert.deepEqual(ids(next), ['shared2']);
    await assertSucceeds(list(BOB, shared, newest, limit(100)));
  });
  it('allows all of the user\'s own recipes', async () => {
    const own = await assertSucceeds(list(ALICE, where('uid', '==', ALICE)));
    assert.equal(own.size, 3);
    await assertSucceeds(list(ALICE, where('uid', '==', ALICE), shared, newest, limit(20)));
  });
  it('denies reading the whole collection', async () => {
    await assertFails(list(BOB));
    await assertFails(list(BOB, limit(10)));
    await assertFails(list(BOB, newest, limit(10)));
  });
  it('denies shared recipes without a limit, or with a too high one', async () => {
    await assertFails(list(BOB, shared));
    await assertFails(list(BOB, shared, newest, limit(101)));
  });
  it('denies listing another user\'s recipes that are not shared', async () => {
    await assertFails(list(BOB, where('uid', '==', ALICE)));
    await assertFails(list(BOB, where('isFavourite', '==', false), limit(10)));
  });
  it('denies unauthenticated listing', () => assertFails(list(null, shared, newest, limit(10))));
});

describe('recipes/{id}/variants', () => {
  beforeEach(async () => {
    await seed('recipes/r1', recipe(ALICE));
    await seed('recipes/r1/variants/v1', variant('v1'));
  });
  const ref = (uid, id = 'v2', recipeId = 'r1') => doc(db(uid), `recipes/${recipeId}/variants/${id}`);

  it('allows any signed-in user to read', () => assertSucceeds(getDoc(ref(BOB, 'v1'))));
  it('denies unauthenticated read', () => assertFails(getDoc(ref(null, 'v1'))));

  it('allows recipe owner to create an app-shaped variant', () => assertSucceeds(setDoc(ref(ALICE), variant('v2'))));
  it('allows a variant with the origin fields', () =>
    assertSucceeds(setDoc(ref(ALICE), variant('v2', { aiGenerated: true, aiModel: 'vendor/some-model' }))));
  it('denies changing the origin of a variant', async () => {
    await seed('recipes/r1/variants/v1', variant('v1', { aiGenerated: true }));
    await assertFails(updateDoc(ref(ALICE, 'v1'), { aiGenerated: false }));
    await assertSucceeds(updateDoc(ref(ALICE, 'v1'), { isPinned: true }));
  });
  it('denies non-owner create', () => assertFails(setDoc(ref(BOB), variant('v2'))));
  it('denies create when the parent recipe does not exist', () =>
    assertFails(setDoc(ref(ALICE, 'v1', 'missing'), variant('v1'))));
  it('denies invalid variants', async () => {
    const { label, ...noLabel } = variant('v2');
    await assertFails(setDoc(ref(ALICE), noLabel));
    await assertFails(setDoc(ref(ALICE), variant('v2', { id: 'other' })));
    await assertFails(setDoc(ref(ALICE), variant('v2', { extra: 1 })));
    await assertFails(setDoc(ref(ALICE), variant('v2', { label: 'x'.repeat(101) })));
    await assertFails(setDoc(ref(ALICE), variant('v2', { ingredients: 'Morot' })));
    await assertFails(setDoc(ref(ALICE), variant('v2', { instructions: ['Koka', null] })));
    await assertFails(setDoc(ref(ALICE), variant('v2', { ingredients: [null] })));
    await assertFails(setDoc(ref(ALICE), variant('v2', { nutrientsPerServing: [null] })));
    await assertFails(setDoc(ref(ALICE), variant('v2', { difficulty: 'IMPOSSIBLE' })));
    await assertFails(setDoc(ref(ALICE), variant('v2', { createdAt: 'yesterday' })));
    await assertFails(setDoc(ref(ALICE), variant('v2', { aiGenerated: 'yes' })));
    await assertFails(setDoc(ref(ALICE), variant('v2', { aiModel: 'x'.repeat(101) })));
  });

  it('denies lists that are too large or wrongly shaped', async () => {
    for (const [name, extra] of badLists) await assertFails(setDoc(ref(ALICE), variant('v2', extra)), name);
  });
  it('allows a variant with every field at its limit', () =>
    assertSucceeds(setDoc(ref(ALICE), variant('v2', { ...fullContent, label: 'x'.repeat(100) }))));

  it('allows recipe owner to pin and delete', async () => {
    await assertSucceeds(updateDoc(ref(ALICE, 'v1'), { isPinned: true }));
    await assertSucceeds(deleteDoc(ref(ALICE, 'v1')));
  });
  it('denies updating anything but isPinned', async () => {
    await assertFails(updateDoc(ref(ALICE, 'v1'), { title: 'Annan' }));
    await assertFails(updateDoc(ref(ALICE, 'v1'), { isPinned: 'yes' }));
  });
  it('denies non-owner pin and delete', async () => {
    await assertFails(updateDoc(ref(BOB, 'v1'), { isPinned: true }));
    await assertFails(deleteDoc(ref(BOB, 'v1')));
  });
  it('allows admin to delete variants', () =>
    assertSucceeds(deleteDoc(doc(adminDb(), 'recipes/r1/variants/v1'))));
});
describe('recipe_of_the_month and video_generation_history', () => {
  beforeEach(async () => {
    await seed('recipe_of_the_month/m1', { recipeId: 'r1', monthOf: '2026-10' });
    await seed('video_generation_history/r1', { selectedAt: null });
  });

  it('allows public read', async () => {
    await assertSucceeds(getDoc(doc(db(), 'recipe_of_the_month/m1')));
    await assertSucceeds(getDoc(doc(db(), 'video_generation_history/r1')));
  });
  it('denies client writes', async () => {
    await assertFails(setDoc(doc(db(ALICE), 'recipe_of_the_month/m2'), { recipeId: 'r1' }));
    await assertFails(setDoc(doc(db(ALICE), 'video_generation_history/r2'), { selectedAt: null }));
  });
});

describe('users/{uid}', () => {
  it('allows owner read, denies others', async () => {
    await seed(`users/${ALICE}`, { betaInteractionCount: 1 });
    await assertSucceeds(getDoc(doc(db(ALICE), `users/${ALICE}`)));
    await assertFails(getDoc(doc(db(BOB), `users/${ALICE}`)));
    await assertFails(getDoc(doc(db(), `users/${ALICE}`)));
  });

  it('allows owner to create with preferences', () =>
    assertSucceeds(setDoc(doc(db(ALICE), `users/${ALICE}`), { preferences: { summary: 'Gillar chili' } })));
  it("denies writing someone else's doc", () =>
    assertFails(setDoc(doc(db(BOB), `users/${ALICE}`), { preferences: { summary: 'x' } })));
  it('denies unknown top-level fields', () =>
    assertFails(setDoc(doc(db(ALICE), `users/${ALICE}`), { isAdmin: true })));
  it('denies deleting the user doc', async () => {
    await seed(`users/${ALICE}`, { betaInteractionCount: 3 });
    await assertFails(deleteDoc(doc(db(ALICE), `users/${ALICE}`)));
  });

  describe('subcollections', () => {
    for (const sub of ['chat_history', 'liked_messages', 'lists']) {
      it(`allows owner read/write on ${sub}, denies others`, async () => {
        await assertSucceeds(setDoc(doc(db(ALICE), `users/${ALICE}/${sub}/x`), { text: 'hej' }));
        await assertSucceeds(getDoc(doc(db(ALICE), `users/${ALICE}/${sub}/x`)));
        await assertFails(getDoc(doc(db(BOB), `users/${ALICE}/${sub}/x`)));
        await assertFails(setDoc(doc(db(BOB), `users/${ALICE}/${sub}/y`), { text: 'hej' }));
      });
    }
    it('denies unknown subcollections', () =>
      assertFails(setDoc(doc(db(ALICE), `users/${ALICE}/secrets/x`), { a: 1 })));
  });

  describe('betaInteractionCount', () => {
    const ref = () => doc(db(ALICE), `users/${ALICE}`);

    // Server-owned: chef-backend increments it with the Admin SDK, which bypasses the rules.
    it('denies create with a count', () => assertFails(setDoc(ref(), { betaInteractionCount: 1 })));
    it('denies create with count 0', () => assertFails(setDoc(ref(), { betaInteractionCount: 0 })));
    it('denies adding the field to a doc without it', async () => {
      await seed(`users/${ALICE}`, { preferences: { summary: 'x' } });
      await assertFails(updateDoc(ref(), { betaInteractionCount: increment(1) }));
    });
    it('denies +1 via FieldValue.increment', async () => {
      await seed(`users/${ALICE}`, { betaInteractionCount: 4 });
      await assertFails(updateDoc(ref(), { betaInteractionCount: increment(1) }));
    });
    it('denies +2', async () => {
      await seed(`users/${ALICE}`, { betaInteractionCount: 4 });
      await assertFails(updateDoc(ref(), { betaInteractionCount: increment(2) }));
    });
    it('denies decrement', async () => {
      await seed(`users/${ALICE}`, { betaInteractionCount: 4 });
      await assertFails(updateDoc(ref(), { betaInteractionCount: 3 }));
    });
    it('denies non-numeric value', async () => {
      await seed(`users/${ALICE}`, { betaInteractionCount: 4 });
      await assertFails(updateDoc(ref(), { betaInteractionCount: '5' }));
    });
    it('allows updating preferences while leaving the count untouched', async () => {
      await seed(`users/${ALICE}`, { betaInteractionCount: 4 });
      await assertSucceeds(updateDoc(ref(), { preferences: { summary: 'Vegetariskt' } }));
    });
    it('allows merge-set of preferences', async () => {
      await seed(`users/${ALICE}`, { betaInteractionCount: 4 });
      await assertSucceeds(setDoc(ref(), { preferences: { summary: 'x' } }, { merge: true }));
    });
    it('allows writing the unchanged count back', async () => {
      await seed(`users/${ALICE}`, { betaInteractionCount: 4 });
      await assertSucceeds(setDoc(ref(), { betaInteractionCount: 4, preferences: { summary: 'x' } }));
    });
    it('denies a non-merge set that would wipe the count', async () => {
      await seed(`users/${ALICE}`, { betaInteractionCount: 4 });
      await assertFails(setDoc(ref(), { preferences: { summary: 'x' } }));
    });
  });
});

describe('profiles/{uid}', () => {
  const profile = (extra = {}) => ({ displayName: 'Anna', updatedAt: Timestamp.now(), ...extra });
  const ref = (uid = ALICE, owner = ALICE) => doc(db(uid), `profiles/${owner}`);
  const seedProfile = () => seed(`profiles/${ALICE}`, profile());

  it('allows the owner to create, update and delete', async () => {
    await assertSucceeds(setDoc(ref(), profile()));
    await assertSucceeds(setDoc(ref(), profile({ displayName: 'Anna B' })));
    await assertSucceeds(deleteDoc(ref()));
  });

  it('allows any signed-in user to get one profile', async () => {
    await seedProfile();
    await assertSucceeds(getDoc(ref(BOB)));
  });

  it('allows getting a profile that does not exist', () => assertSucceeds(getDoc(ref(BOB))));

  it('denies listing, also the own profile', async () => {
    await seedProfile();
    await assertFails(getDocs(collection(db(BOB), 'profiles')));
    await assertFails(getDocs(query(collection(db(ALICE), 'profiles'), where('displayName', '==', 'Anna'))));
  });

  it('denies signed-out reads and writes', async () => {
    await assertFails(setDoc(ref(null), profile()));
    await seedProfile();
    await assertFails(getDoc(ref(null)));
    await assertFails(deleteDoc(ref(null)));
  });

  it("denies writing another user's profile", async () => {
    await assertFails(setDoc(ref(BOB), profile()));
    await seedProfile();
    await assertFails(setDoc(ref(BOB), profile({ displayName: 'Bob' })));
    await assertFails(updateDoc(ref(BOB), { displayName: 'Bob' }));
    await assertFails(deleteDoc(ref(BOB)));
  });

  it('denies an extra field', () => assertFails(setDoc(ref(), profile({ email: 'a@example.com' }))));

  it('denies a missing field', async () => {
    await assertFails(setDoc(ref(), { displayName: 'Anna' }));
    await assertFails(setDoc(ref(), { updatedAt: Timestamp.now() }));
  });

  it('denies wrong types', async () => {
    await assertFails(setDoc(ref(), profile({ displayName: 42 })));
    await assertFails(setDoc(ref(), profile({ displayName: null })));
    await assertFails(setDoc(ref(), profile({ updatedAt: '2026-01-01T00:00:00Z' })));
  });

  it('allows names of 2 and 30 characters', async () => {
    await assertSucceeds(setDoc(ref(), profile({ displayName: 'Bo' })));
    await assertSucceeds(setDoc(ref(), profile({ displayName: 'a'.repeat(30) })));
  });

  // As Kotlin's String.length, which the app validates with.
  it('counts an emoji as two characters', async () => {
    await assertSucceeds(setDoc(ref(), profile({ displayName: '🍲'.repeat(15) })));
    await assertFails(setDoc(ref(), profile({ displayName: '🍲'.repeat(16) })));
  });

  it('denies names that are too short or too long', async () => {
    for (const displayName of ['', 'a', 'a'.repeat(31)]) {
      await assertFails(setDoc(ref(), profile({ displayName })));
    }
  });

  it('denies line breaks and other control characters', async () => {
    for (const c of ['\n', '\r', '\t', '\u0000', '\u007f', '\u0085', '\u2028', '\u2029']) {
      for (const displayName of [`An${c}na`, `${c}Anna`, `Anna${c}`]) {
        await assertFails(setDoc(ref(), profile({ displayName })));
      }
    }
  });

  it('denies leading and trailing spaces, also non-breaking ones', async () => {
    for (const displayName of [' Anna', 'Anna ', '\u00a0Anna', 'Anna\u00a0', '  ']) {
      await assertFails(setDoc(ref(), profile({ displayName })));
    }
  });

  it('denies "@", so that an email address cannot be the name', async () => {
    for (const displayName of ['anna@example.com', '@anna', 'anna@', 'An@na']) {
      await assertFails(setDoc(ref(), profile({ displayName })));
    }
  });

  it('allows spaces and non-ASCII letters inside the name', () =>
    assertSucceeds(setDoc(ref(), profile({ displayName: 'Åsa Öberg-Lé' }))));

  it('denies a future updatedAt beyond clock skew', async () => {
    const inHours = (h) => Timestamp.fromMillis(Date.now() + h * 3600_000);
    await assertSucceeds(setDoc(ref(), profile({ updatedAt: inHours(1) })));
    await assertFails(setDoc(ref(), profile({ updatedAt: inHours(48) })));
  });

  it('denies an update that leaves an invalid document', async () => {
    await seedProfile();
    await assertFails(updateDoc(ref(), { displayName: 'a' }));
    await assertFails(updateDoc(ref(), { bio: 'x' }));
  });
});

describe('recipe likes', () => {
  const CAROL = 'carol';
  const mark = (uid, id = 'r1', as = uid) => doc(db(as), `users/${uid}/recipe_likes/${id}`);
  const counter = (uid, id = 'r1') => doc(db(uid), `recipe_likes/${id}`);
  const newMark = () => ({ createdAt: serverTimestamp() });

  const read = async (path) => {
    let data;
    await env.withSecurityRulesDisabled(async (ctx) => {
      data = (await getDoc(doc(ctx.firestore(), path))).data();
    });
    return data;
  };
  const countOf = async (id = 'r1') => (await read(`recipe_likes/${id}`))?.count;

  const seedRecipe = (extra = {}, id = 'r1') => seed(`recipes/${id}`, recipe(ALICE, { id, ...extra }));
  const seedMark = (uid, id = 'r1') =>
    seed(`users/${uid}/recipe_likes/${id}`, { createdAt: Timestamp.now() });
  const seedCount = (count, id = 'r1') => seed(`recipe_likes/${id}`, { count });
  const seedLikedBy = async (...uids) => {
    for (const uid of uids) await seedMark(uid);
    await seedCount(uids.length);
  };

  // A batch on behalf of `uid`, with the writes that `build` adds.
  const commit = (uid, build) => {
    const store = db(uid);
    const batch = writeBatch(store);
    build(batch, (path) => doc(store, path));
    return batch.commit();
  };
  const like = (uid, count, id = 'r1') =>
    commit(uid, (batch, ref) => {
      batch.set(ref(`users/${uid}/recipe_likes/${id}`), newMark());
      batch.set(ref(`recipe_likes/${id}`), { count });
    });
  // count 0 is written; null deletes the counter document.
  const unlike = (uid, count, id = 'r1') =>
    commit(uid, (batch, ref) => {
      batch.delete(ref(`users/${uid}/recipe_likes/${id}`));
      if (count === null) batch.delete(ref(`recipe_likes/${id}`));
      else batch.set(ref(`recipe_likes/${id}`), { count });
    });

  beforeEach(() => seedRecipe());

  it('creates a missing counter with 1 and adds one per user', async () => {
    await assertSucceeds(like(BOB, 1));
    await assertSucceeds(like(CAROL, 2));
    assert.equal(await countOf(), 2);
  });

  it('allows incrementing with increment()', () =>
    assertSucceeds(
      commit(BOB, (batch, ref) => {
        batch.set(ref(`users/${BOB}/recipe_likes/r1`), newMark());
        batch.set(ref('recipe_likes/r1'), { count: increment(1) }, { merge: true });
      })
    ));

  it('allows liking a recipe without an owner', async () => {
    const { uid, ...orphan } = recipe(ALICE);
    await seed('recipes/r1', orphan);
    await assertSucceeds(like(BOB, 1));
  });

  it('allows unliking, by writing 0 or deleting the counter', async () => {
    await seedLikedBy(BOB, CAROL);
    await assertSucceeds(unlike(BOB, 1));
    await assertSucceeds(unlike(CAROL, 0));
    await assertSucceeds(like(CAROL, 1));
    await assertSucceeds(unlike(CAROL, null));
    assert.equal(await countOf(), undefined);
  });

  it('allows unliking after the recipe stopped being shared or was deleted', async () => {
    await seedLikedBy(BOB, CAROL);
    await seedRecipe({ isFavourite: false });
    await assertSucceeds(unlike(BOB, 1));
    await env.withSecurityRulesDisabled((ctx) => deleteDoc(doc(ctx.firestore(), 'recipes/r1')));
    await assertSucceeds(unlike(CAROL, null));
  });

  it('allows removing a mark alone when the counter is missing', async () => {
    await seedMark(BOB);
    await assertSucceeds(deleteDoc(mark(BOB)));
  });

  it('denies liking twice', async () => {
    await assertSucceeds(like(BOB, 1));
    await assertFails(like(BOB, 2));
    await assertFails(like(BOB, 1));
    await assertFails(updateDoc(counter(BOB), { count: 2 }));
  });

  it('denies a jump of 2, and a new counter that does not start at 1', async () => {
    await assertFails(like(BOB, 2));
    await assertFails(like(BOB, 0));
    await seedCount(3);
    await assertFails(like(BOB, 5));
    await assertFails(like(BOB, 3));
    assert.equal(await countOf(), 3);
  });

  it('denies counting twice with several writes in one batch', async () => {
    await seedCount(3);
    await assertFails(
      commit(BOB, (batch, ref) => {
        batch.set(ref(`users/${BOB}/recipe_likes/r1`), newMark());
        batch.update(ref('recipe_likes/r1'), { count: 4 });
        batch.update(ref('recipe_likes/r1'), { count: 5 });
      })
    );
    await seedLikedBy(BOB, CAROL);
    await assertFails(
      commit(BOB, (batch, ref) => {
        batch.delete(ref(`users/${BOB}/recipe_likes/r1`));
        batch.update(ref('recipe_likes/r1'), { count: 1 });
        batch.update(ref('recipe_likes/r1'), { count: 0 });
      })
    );
    assert.equal(await countOf(), 2);
  });

  it('denies a count without a mark', async () => {
    await assertFails(setDoc(counter(BOB), { count: 1 }));
    await seedCount(3);
    await assertFails(updateDoc(counter(BOB), { count: 4 }));
    await assertFails(updateDoc(counter(BOB), { count: 2 }));
    await assertFails(deleteDoc(counter(BOB)));
    await seedCount(1);
    await assertFails(deleteDoc(counter(BOB)));
    await assertFails(deleteDoc(counter(ALICE)));
  });

  it('denies a mark without its counter step', async () => {
    await assertFails(setDoc(mark(BOB), newMark()));
    await seedCount(3);
    await assertFails(setDoc(mark(BOB), newMark()));
    await seedLikedBy(BOB, CAROL);
    await assertFails(deleteDoc(mark(BOB)));
  });

  it('denies deleting a counter that others still count on', async () => {
    await seedLikedBy(BOB, CAROL);
    await assertFails(unlike(BOB, null));
  });

  it('denies going below zero', async () => {
    await seedMark(BOB);
    await seedCount(0);
    await assertFails(unlike(BOB, -1));
    await assertFails(unlike(BOB, null));
  });

  it('denies unliking what the caller has not liked', async () => {
    await seedLikedBy(CAROL);
    await assertFails(unlike(BOB, 0));
    await assertFails(unlike(BOB, null));
  });

  it("denies someone else's mark", async () => {
    await assertFails(
      commit(BOB, (batch, ref) => {
        batch.set(ref(`users/${CAROL}/recipe_likes/r1`), newMark());
        batch.set(ref('recipe_likes/r1'), { count: 1 });
      })
    );
    await seedLikedBy(CAROL);
    await assertFails(deleteDoc(mark(CAROL, 'r1', BOB)));
    await assertFails(getDoc(mark(CAROL, 'r1', BOB)));
    await assertFails(getDocs(collection(db(BOB), `users/${CAROL}/recipe_likes`)));
  });

  it('allows the owner to read the own mark, present or not', async () => {
    await assertSucceeds(getDoc(mark(BOB)));
    await seedMark(BOB);
    await assertSucceeds(getDoc(mark(BOB)));
  });

  it('denies changing a mark', async () => {
    await seedLikedBy(BOB);
    await assertFails(updateDoc(mark(BOB), { createdAt: serverTimestamp() }));
  });

  it('denies liking the own recipe', () => assertFails(like(ALICE, 1)));

  it('denies liking an unshared or missing recipe', async () => {
    await seedRecipe({ isFavourite: false }, 'private');
    await assertFails(like(BOB, 1, 'private'));
    await assertFails(like(BOB, 1, 'missing'));
    // Also with a counter left from the time it was shared.
    await seedCount(2, 'private');
    await assertFails(like(BOB, 3, 'private'));
  });

  it('denies extra fields and wrong types', async () => {
    const likeWith = (markData, counterData) =>
      commit(BOB, (batch, ref) => {
        batch.set(ref(`users/${BOB}/recipe_likes/r1`), markData);
        batch.set(ref('recipe_likes/r1'), counterData);
      });
    await assertFails(likeWith({ ...newMark(), note: 'x' }, { count: 1 }));
    await assertFails(likeWith({}, { count: 1 }));
    await assertFails(likeWith({ createdAt: Timestamp.fromMillis(0) }, { count: 1 }));
    await assertFails(likeWith({ createdAt: '2026-01-01T00:00:00Z' }, { count: 1 }));
    await assertFails(likeWith(newMark(), { count: 1, by: BOB }));
    await assertFails(likeWith(newMark(), { count: '1' }));
  });

  it('denies listing counters', async () => {
    await seedCount(1);
    await assertSucceeds(getDoc(counter(BOB)));
    await assertSucceeds(getDoc(counter(BOB, 'none')));
    await assertFails(getDocs(collection(db(BOB), 'recipe_likes')));
    await assertFails(getDocs(query(collection(db(BOB), 'recipe_likes'), limit(1))));
  });

  it('denies signed-out reads and writes', async () => {
    await assertFails(like(null, 1));
    await seedLikedBy(BOB);
    await assertFails(getDoc(counter(null)));
    await assertFails(getDoc(mark(BOB, 'r1', null)));
    await assertFails(deleteDoc(mark(BOB, 'r1', null)));
  });

  // The app's LikeRepositoryImpl.setLiked, with the web SDK. A transaction that another one overtook
  // is refused by the rules before the SDK sees the conflict, so a refusal is retried.
  const setLiked = async (uid, liked, attempts = 10) => {
    for (let attempt = 1; ; attempt++) {
      try {
        return await setLikedOnce(uid, liked);
      } catch (e) {
        if (e.code !== 'permission-denied' || attempt >= attempts) throw e;
        await new Promise((resolve) => setTimeout(resolve, Math.random() * 100 * attempt));
      }
    }
  };
  const setLikedOnce = (uid, liked) => {
    const store = db(uid);
    const markRef = doc(store, `users/${uid}/recipe_likes/r1`);
    const countRef = doc(store, 'recipe_likes/r1');
    return runTransaction(store, async (tx) => {
      const has = (await tx.get(markRef)).exists();
      const count = (await tx.get(countRef)).data()?.count;
      if (has === liked) return;
      if (liked) {
        tx.set(markRef, newMark());
        tx.set(countRef, { count: (count ?? 0) + 1 });
      } else {
        tx.delete(markRef);
        if (count === undefined) return;
        if (count <= 1) tx.delete(countRef);
        else tx.set(countRef, { count: count - 1 });
      }
    });
  };

  it('allows the transaction the app runs, also repeated', async () => {
    await assertSucceeds(setLiked(BOB, true));
    await assertSucceeds(setLiked(BOB, true));
    assert.equal(await countOf(), 1);
    await assertSucceeds(setLiked(BOB, false));
    await assertSucceeds(setLiked(BOB, false));
    assert.equal(await countOf(), undefined);
  });

  it('counts several users liking at the same time', async () => {
    const users = Array.from({ length: 5 }, (_, i) => `user${i}`);
    await Promise.all(users.map((uid) => setLiked(uid, true)));
    assert.equal(await countOf(), 5);
    await Promise.all(users.map((uid) => setLiked(uid, false)));
    assert.equal(await countOf(), undefined);
  });
});
