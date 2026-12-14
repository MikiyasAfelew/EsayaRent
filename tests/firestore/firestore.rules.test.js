
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} from "@firebase/rules-unit-testing";

import { readFileSync } from "node:fs";

import {
  doc,
  getDoc,
  setDoc,
  updateDoc
} from "firebase/firestore";

import { after, before, test } from "node:test";

const projectId = "renteasy-rules-test";
let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId,
    firestore: {
      rules: readFileSync("firestore.rules", "utf8"),
      host: "127.0.0.1",
      port: 8081
    }
  });

  await testEnv.clearFirestore();

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();

    await setDoc(doc(db, "users/alice"), {
      fullName: "Alice",
      email: "alice@example.com",
      phone: "123456789",
      isOwner: false,
      verificationLevel: "BASIC",
      joinedAt: Date.now()
    });

    await setDoc(doc(db, "support_tickets/ticket-alice"), {
      id: "ticket-alice",
      userId: "alice",
      userEmail: "alice@example.com",
      subject: "Test ticket",
      message: "Test message",
      timestamp: Date.now(),
      status: "OPEN"
    });

    await setDoc(doc(db, "support_tickets/ticket-bob"), {
      id: "ticket-bob",
      userId: "bob",
      userEmail: "bob@example.com",
      subject: "Another ticket",
      message: "Another message",
      timestamp: Date.now(),
      status: "OPEN"
    });
  });
});

after(async () => {
  await testEnv.cleanup();
});

// USER PROFILE TESTS

test("a user can read their own profile", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertSucceeds(getDoc(doc(db, "users/alice")));
});

test("a user cannot read another user's profile", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(getDoc(doc(db, "users/bob")));
});

test("an unauthenticated user cannot read a profile", async () => {
  const db = testEnv.unauthenticatedContext().firestore();

  await assertFails(getDoc(doc(db, "users/alice")));
});

test("a user can update their own profile", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertSucceeds(
    updateDoc(doc(db, "users/alice"), {
      fullName: "Alice Updated"
    })
  );
});

test("a user cannot change their owner role", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    updateDoc(doc(db, "users/alice"), {
      isOwner: true
    })
  );
});

test("a user cannot change their verification level to VERIFIED", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    updateDoc(doc(db, "users/alice"), {
      verificationLevel: "VERIFIED"
    })
  );
});

test("a user can change BASIC to PENDING_REVIEW", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertSucceeds(
    updateDoc(doc(db, "users/alice"), {
      verificationLevel: "PENDING_REVIEW"
    })
  );
});

test("a user can create their own BASIC profile", async () => {
  const db = testEnv.authenticatedContext("bob").firestore();

  await assertSucceeds(
    setDoc(doc(db, "users/bob"), {
      fullName: "Bob",
      email: "bob@example.com",
      phone: "987654321",
      isOwner: false,
      verificationLevel: "BASIC",
      joinedAt: Date.now()
    })
  );
});

test("a user cannot create another user's profile", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    setDoc(doc(db, "users/bob"), {
      fullName: "Bob",
      email: "bob@example.com",
      phone: "987654321",
      isOwner: false,
      verificationLevel: "BASIC",
      joinedAt: Date.now()
    })
  );
});

// SUPPORT TICKET TESTS

test("a user can create their own support ticket", async () => {
  const db = testEnv.authenticatedContext("charlie").firestore();

  await assertSucceeds(
    setDoc(doc(db, "support_tickets/ticket-charlie"), {
      id: "ticket-charlie",
      userId: "charlie",
      userEmail: "charlie@example.com",
      subject: "Help needed",
      message: "I need help",
      timestamp: Date.now(),
      status: "OPEN"
    })
  );
});

test("a user can read their own support ticket", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertSucceeds(
    getDoc(doc(db, "support_tickets/ticket-alice"))
  );
});

test("a user cannot read another user's support ticket", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    getDoc(doc(db, "support_tickets/ticket-bob"))
  );
});

test("a user cannot create a ticket for another user", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    setDoc(doc(db, "support_tickets/fake-ticket"), {
      id: "fake-ticket",
      userId: "bob",
      userEmail: "bob@example.com",
      subject: "Fake ticket",
      message: "Not my ticket",
      timestamp: Date.now(),
      status: "OPEN"
    })
  );
});

test("a user cannot change their support ticket status", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    updateDoc(doc(db, "support_tickets/ticket-alice"), {
      status: "CLOSED"
    })
  );
});

test("an unauthenticated user cannot create a support ticket", async () => {
  const db = testEnv.unauthenticatedContext().firestore();

  await assertFails(
    setDoc(doc(db, "support_tickets/anonymous-ticket"), {
      id: "anonymous-ticket",
      userId: "anonymous",
      userEmail: "anonymous@example.com",
      subject: "Help",
      message: "Need help",
      timestamp: Date.now(),
      status: "OPEN"
    })
  );
});

// IDENTITY VERIFICATION TESTS

test("a user can submit their own verification", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertSucceeds(
    setDoc(doc(db, "verifications/alice"), {
      userId: "alice",
      userName: "Alice",
      userEmail: "alice@example.com",
      isOwner: false,
      status: "PENDING_REVIEW",
      submittedAt: Date.now()
    })
  );
});

test("a user cannot submit verification for another user", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    setDoc(doc(db, "verifications/bob"), {
      userId: "bob",
      userName: "Bob",
      userEmail: "bob@example.com",
      isOwner: false,
      status: "PENDING_REVIEW",
      submittedAt: Date.now()
    })
  );
});

test("a user cannot submit an already approved verification", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    setDoc(doc(db, "verifications/alice"), {
      userId: "alice",
      userName: "Alice",
      userEmail: "alice@example.com",
      isOwner: false,
      status: "VERIFIED",
      submittedAt: Date.now()
    })
  );
});

test("a user can read their own verification", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), "verifications/david"), {
      userId: "david",
      userName: "David",
      userEmail: "david@example.com",
      isOwner: false,
      status: "PENDING_REVIEW",
      submittedAt: Date.now()
    });
  });

  const db = testEnv.authenticatedContext("david").firestore();

  await assertSucceeds(
    getDoc(doc(db, "verifications/david"))
  );
});

test("a user cannot read another user's verification", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await setDoc(
      doc(context.firestore(), "verifications/bob"),
      {
        userId: "bob",
        userName: "Bob",
        userEmail: "bob@example.com",
        isOwner: false,
        status: "PENDING_REVIEW",
        submittedAt: Date.now()
      }
    );
  });

  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    getDoc(doc(db, "verifications/bob"))
  );
});

test("an unauthenticated user cannot submit verification", async () => {
  const db = testEnv.unauthenticatedContext().firestore();

  await assertFails(
    setDoc(doc(db, "verifications/anonymous"), {
      userId: "anonymous",
      userName: "Anonymous",
      userEmail: "anonymous@example.com",
      isOwner: false,
      status: "PENDING_REVIEW",
      submittedAt: Date.now()
    })
  );
});
