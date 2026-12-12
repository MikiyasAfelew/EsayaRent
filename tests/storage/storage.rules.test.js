import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} from "@firebase/rules-unit-testing";

import { readFileSync } from "node:fs";
import { doc, setDoc } from "firebase/firestore";
import {
  ref,
  uploadBytes,
  getBytes,
  deleteObject
} from "firebase/storage";
import { after, before, test } from "node:test";

const projectId = "renteasy-rules-test";
let testEnv;

const SMALL_BYTES = new Uint8Array([1, 2, 3, 4]);
const IMAGE_META = { contentType: "image/jpeg" };
const TEXT_META = { contentType: "text/plain" };

const userStorage = (uid) => testEnv.authenticatedContext(uid).storage();
const adminStorage = (uid = "admin-user") =>
  testEnv.authenticatedContext(uid, { admin: true }).storage();
const anonStorage = () => testEnv.unauthenticatedContext().storage();

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId,
    firestore: {
      rules: readFileSync("firestore.rules", "utf8"),
      host: "127.0.0.1",
      port: 8081
    },
    storage: {
      rules: readFileSync("storage.rules", "utf8"),
      host: "127.0.0.1",
      port: 9199
    }
  });

  await testEnv.clearFirestore();
  await testEnv.clearStorage();

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const storage = context.storage();

    await setDoc(doc(db, "properties/prop-existing"), {
      id: "prop-existing",
      ownerId: "owner-1",
      status: "APPROVED",
      verified: true
    });

    await uploadBytes(
      ref(storage, "verifications/alice/seeded_id.jpg"),
      SMALL_BYTES,
      IMAGE_META
    );
    await uploadBytes(
      ref(storage, "avatars/alice.jpg"),
      SMALL_BYTES,
      IMAGE_META
    );
    await uploadBytes(
      ref(storage, "properties/prop-existing/0.jpg"),
      SMALL_BYTES,
      IMAGE_META
    );
  });
});

after(async () => {
  await testEnv.cleanup();
});

// VERIFICATION DOCUMENT PRIVACY TESTS

test("verification documents are readable only by owner and admin", async () => {
  const path = "verifications/alice/seeded_id.jpg";

  await assertSucceeds(getBytes(ref(userStorage("alice"), path)));
  await assertSucceeds(getBytes(ref(adminStorage(), path)));
  await assertFails(getBytes(ref(userStorage("bob"), path)));
  await assertFails(getBytes(ref(anonStorage(), path)));
});

test("only the owner can upload valid verification images under 5 MB", async () => {
  const alicePath = "verifications/alice/id_front.jpg";
  const oversized = new Uint8Array(5 * 1024 * 1024 + 1);

  await assertSucceeds(
    uploadBytes(ref(userStorage("alice"), alicePath), SMALL_BYTES, IMAGE_META)
  );
  await assertFails(
    uploadBytes(ref(userStorage("bob"), alicePath), SMALL_BYTES, IMAGE_META)
  );
  await assertFails(
    uploadBytes(ref(anonStorage(), alicePath), SMALL_BYTES, IMAGE_META)
  );
  await assertFails(
    uploadBytes(
      ref(userStorage("alice"), "verifications/alice/bad.txt"),
      SMALL_BYTES,
      TEXT_META
    )
  );
  await assertFails(
    uploadBytes(
      ref(userStorage("alice"), "verifications/alice/huge.jpg"),
      oversized,
      IMAGE_META
    )
  );
});

// AVATAR TESTS

test("avatars are public-read and owner-only image upload under 2 MB", async () => {
  const oversized = new Uint8Array(2 * 1024 * 1024 + 1);

  await assertSucceeds(getBytes(ref(anonStorage(), "avatars/alice.jpg")));
  await assertSucceeds(
    uploadBytes(
      ref(userStorage("bob"), "avatars/bob.jpg"),
      SMALL_BYTES,
      IMAGE_META
    )
  );
  await assertFails(
    uploadBytes(
      ref(userStorage("bob"), "avatars/alice.jpg"),
      SMALL_BYTES,
      IMAGE_META
    )
  );
  await assertFails(
    uploadBytes(
      ref(userStorage("bob"), "avatars/bob.jpg"),
      SMALL_BYTES,
      TEXT_META
    )
  );
  await assertFails(
    uploadBytes(
      ref(userStorage("bob"), "avatars/bob.jpg"),
      oversized,
      IMAGE_META
    )
  );
});

// PROPERTY IMAGE OVERWRITE & CROSS-SERVICE CHECKS

test("new property photos can be uploaded before doc exists, but existing ones are owner-only", async () => {
  await assertSucceeds(getBytes(ref(anonStorage(), "properties/prop-existing/0.jpg")));

  await assertSucceeds(
    uploadBytes(
      ref(userStorage("owner-1"), "properties/prop-new/0.jpg"),
      SMALL_BYTES,
      IMAGE_META
    )
  );

  await assertSucceeds(
    uploadBytes(
      ref(userStorage("owner-1"), "properties/prop-existing/0.jpg"),
      SMALL_BYTES,
      IMAGE_META
    )
  );

  await assertFails(
    uploadBytes(
      ref(userStorage("attacker"), "properties/prop-existing/0.jpg"),
      SMALL_BYTES,
      IMAGE_META
    )
  );

  await assertFails(
    uploadBytes(
      ref(anonStorage(), "properties/prop-new/1.jpg"),
      SMALL_BYTES,
      IMAGE_META
    )
  );

  await assertFails(
    uploadBytes(
      ref(userStorage("owner-1"), "properties/prop-existing/bad.txt"),
      SMALL_BYTES,
      TEXT_META
    )
  );
});

test("only admins can delete property photos", async () => {
  const photoPath = "properties/prop-existing/0.jpg";

  await assertFails(deleteObject(ref(userStorage("owner-1"), photoPath)));
  await assertSucceeds(deleteObject(ref(adminStorage(), photoPath)));
});
