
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
  updateDoc,
  deleteDoc
} from "firebase/firestore";

import { after, before, test } from "node:test";

const projectId = "renteasy-rules-test";
let testEnv;

const userDb = (uid) => testEnv.authenticatedContext(uid).firestore();
const adminDb = (uid = "admin-user") =>
  testEnv.authenticatedContext(uid, { admin: true }).firestore();
const anonDb = () => testEnv.unauthenticatedContext().firestore();

const makeProperty = (overrides = {}) => ({
  id: "prop-new",
  title: "Bole 2BR Apartment",
  district: "Bole",
  pricePerMonth: 25000,
  ownerId: "owner-1",
  status: "PENDING",
  verified: false,
  ownerRating: 0,
  occupancyRate: 0,
  createdAt: 1700000000000,
  ...overrides
});

const makeBooking = (overrides = {}) => ({
  id: "booking-1",
  propertyId: "prop-approved",
  userId: "renter-1",
  ownerId: "owner-1",
  status: "PENDING",
  paymentStatus: "UNPAID",
  totalPrice: 25000,
  ...overrides
});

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

    await setDoc(doc(db, "users/verified-user"), {
      fullName: "Verified User",
      email: "verified@example.com",
      phone: "555000111",
      isOwner: true,
      verificationLevel: "ID_VERIFIED",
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

    await setDoc(
      doc(db, "properties/prop-approved"),
      makeProperty({
        id: "prop-approved",
        status: "APPROVED",
        verified: true
      })
    );

    await setDoc(
      doc(db, "properties/prop-pending"),
      makeProperty({
        id: "prop-pending",
        status: "PENDING",
        verified: false
      })
    );

    await setDoc(doc(db, "bookings/booking-1"), makeBooking());

    await setDoc(doc(db, "payments/tx-1"), {
      txRef: "tx-1",
      bookingId: "booking-1",
      userId: "renter-1",
      amount: 25000,
      currency: "ETB",
      status: "SUCCESS"
    });

    await setDoc(doc(db, "properties/prop-approved/reviews/rev-1"), {
      bookingId: "booking-1",
      userId: "renter-1",
      rating: 5,
      comment: "Clean place"
    });

    await setDoc(doc(db, "admin_audit_logs/log-1"), {
      adminId: "admin-user",
      action: "APPROVE",
      targetType: "property",
      targetId: "prop-approved"
    });

    await setDoc(doc(db, "notifications_outbox/outbox-1"), {
      userId: "renter-1",
      type: "BOOKING_PAID",
      status: "PENDING"
    });

    await setDoc(doc(db, "users/alice/price_alerts/alert-1"), {
      district: "Bole",
      maxPrice: 30000,
      isEnabled: true
    });

    await setDoc(doc(db, "chats/chat-1"), {
      chatId: "chat-1",
      renterId: "renter-1",
      ownerId: "owner-1",
      lastMessage: "Hello"
    });

    // Worker-only booking/payment records used by A4 rules tests.
    await setDoc(doc(db, "bookings/booking-alice"), {
      id: "booking-alice",
      propertyId: "property-1",
      userId: "alice",
      ownerId: "owner-1",
      status: "PENDING",
      paymentStatus: "UNPAID",
      totalPrice: 15000,
      txRef: "TX-1",
      startDate: 1718000000000,
      endDate: 1720500000000
    });

    await setDoc(doc(db, "payments/TX-1"), {
      txRef: "TX-1",
      bookingId: "booking-alice",
      userId: "alice",
      amount: 15000,
      currency: "ETB",
      method: "CHAPA",
      status: "SUCCESS"
    });

    // A5: public review read model. Reviews/aggregates are Worker-owned.
    await setDoc(doc(db, "properties/property-reviewed"), {
      id: "property-reviewed",
      ownerId: "owner-1",
      ownerName: "Owner",
      title: "Reviewed Villa",
      status: "APPROVED",
      averageRating: 4.5,
      reviewCount: 2
    });

    await setDoc(doc(db, "properties/property-reviewed/reviews/review-alice"), {
      id: "review-alice",
      bookingId: "booking-alice",
      propertyId: "property-reviewed",
      userId: "alice",
      userName: "Alice",
      rating: 5,
      comment: "Great stay",
      createdAt: Date.now(),
      verified: true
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

// USER PRIVILEGE ESCALATION TESTS (B1 / §8.2)

test("a user cannot create a profile with elevated trust fields", async () => {
  for (const [uid, badFields] of [
    ["attacker-admin", { isAdmin: true }],
    ["attacker-rating", { rating: 5 }],
    ["attacker-reviews", { reviewCount: 10 }]
  ]) {
    await assertFails(
      setDoc(doc(userDb(uid), `users/${uid}`), {
        fullName: "Attacker",
        email: `${uid}@example.com`,
        phone: "0911000000",
        isOwner: false,
        verificationLevel: "BASIC",
        joinedAt: Date.now(),
        ...badFields
      })
    );
  }
});

test("a user cannot update restricted trust fields on their profile", async () => {
  for (const badUpdate of [
    { isAdmin: true },
    { rating: 5 },
    { reviewCount: 25 },
    { joinedAt: 0 }
  ]) {
    await assertFails(updateDoc(doc(userDb("alice"), "users/alice"), badUpdate));
  }

  await assertFails(
    updateDoc(doc(userDb("verified-user"), "users/verified-user"), {
      verificationLevel: "FULLY_VERIFIED"
    })
  );
});

test("an admin can read another user's profile and verification", async () => {
  await assertSucceeds(getDoc(doc(adminDb(), "users/alice")));
  await assertSucceeds(getDoc(doc(adminDb(), "verifications/bob")));
});

// PROPERTY SECURITY TESTS (B1 / §8.2)

test("public users can read approved properties, but only owner or admin can read pending ones", async () => {
  await assertSucceeds(getDoc(doc(anonDb(), "properties/prop-approved")));
  await assertFails(getDoc(doc(anonDb(), "properties/prop-pending")));
  await assertFails(getDoc(doc(userDb("renter-1"), "properties/prop-pending")));
  await assertSucceeds(getDoc(doc(userDb("owner-1"), "properties/prop-pending")));
  await assertSucceeds(getDoc(doc(adminDb(), "properties/prop-pending")));
});

test("an owner can create a valid PENDING listing and update safe fields", async () => {
  const db = userDb("owner-1");

  await assertSucceeds(
    setDoc(doc(db, "properties/prop-valid"), makeProperty({ id: "prop-valid" }))
  );
  await assertSucceeds(
    updateDoc(doc(db, "properties/prop-pending"), {
      title: "Updated Bole Apartment",
      pricePerMonth: 27000
    })
  );
});

test("an owner cannot create a property with pre-approved or tampered trust fields", async () => {
  const db = userDb("owner-1");

  for (const badFields of [
    { status: "APPROVED" },
    { verified: true },
    { isVerified: true },
    { ownerRating: 5 },
    { occupancyRate: 100 },
    { averageRating: 5 },
    { reviewCount: 12 },
    { ownerId: "other-owner" }
  ]) {
    await assertFails(
      setDoc(
        doc(db, `properties/prop-bad-${Object.keys(badFields)[0]}`),
        makeProperty(badFields)
      )
    );
  }
});

test("an owner cannot self-approve or alter protected fields on an existing property", async () => {
  const db = userDb("owner-1");

  for (const badUpdate of [
    { status: "APPROVED" },
    { verified: true },
    { isVerified: true },
    { ownerRating: 5 },
    { occupancyRate: 95 },
    { averageRating: 5 },
    { reviewCount: 10 },
    { ownerId: "other-owner" }
  ]) {
    await assertFails(updateDoc(doc(db, "properties/prop-pending"), badUpdate));
  }
});

test("another user cannot update someone else's property, while an admin can approve it", async () => {
  await assertFails(
    updateDoc(doc(userDb("renter-1"), "properties/prop-pending"), {
      title: "Hijacked"
    })
  );
  await assertSucceeds(
    updateDoc(doc(adminDb(), "properties/prop-pending"), {
      status: "APPROVED",
      verified: true
    })
  );
});

// WORKER-ONLY COLLECTIONS (BOOKINGS, PAYMENTS, REVIEWS, AUDIT, OUTBOX)

test("booking and payment reads are restricted to participants and admins", async () => {
  await assertSucceeds(getDoc(doc(userDb("renter-1"), "bookings/booking-1")));
  await assertSucceeds(getDoc(doc(userDb("owner-1"), "bookings/booking-1")));
  await assertSucceeds(getDoc(doc(adminDb(), "bookings/booking-1")));
  await assertFails(getDoc(doc(userDb("outsider"), "bookings/booking-1")));

  await assertSucceeds(getDoc(doc(userDb("renter-1"), "payments/tx-1")));
  await assertSucceeds(getDoc(doc(adminDb(), "payments/tx-1")));
  await assertFails(getDoc(doc(userDb("owner-1"), "payments/tx-1")));
});

test("clients cannot write to Worker-only collections or mark bookings paid", async () => {
  const renter = userDb("renter-1");
  const owner = userDb("owner-1");

  await assertFails(
    setDoc(doc(renter, "bookings/booking-fake"), makeBooking({ id: "booking-fake", paymentStatus: "SUCCESS" }))
  );
  await assertFails(
    updateDoc(doc(owner, "bookings/booking-1"), { status: "CONFIRMED", paymentStatus: "SUCCESS" })
  );
  await assertFails(
    setDoc(doc(renter, "payments/tx-fake"), { bookingId: "booking-1", userId: "renter-1", status: "SUCCESS" })
  );
  await assertFails(
    setDoc(doc(renter, "properties/prop-approved/reviews/rev-fake"), {
      bookingId: "booking-1",
      userId: "renter-1",
      rating: 5
    })
  );
  await assertFails(
    setDoc(doc(adminDb(), "admin_audit_logs/log-fake"), { action: "FAKE" })
  );
  await assertFails(
    setDoc(doc(renter, "notifications_outbox/outbox-fake"), { userId: "renter-1" })
  );

  await assertSucceeds(getDoc(doc(anonDb(), "properties/prop-approved/reviews/rev-1")));
  await assertSucceeds(getDoc(doc(adminDb(), "admin_audit_logs/log-1")));
  await assertFails(getDoc(doc(renter, "admin_audit_logs/log-1")));
  await assertFails(getDoc(doc(adminDb(), "notifications_outbox/outbox-1")));
});

// PRICE ALERTS TESTS

test("price alerts are strictly owner-only", async () => {
  const alice = userDb("alice");
  const bob = userDb("bob");

  await assertSucceeds(getDoc(doc(alice, "users/alice/price_alerts/alert-1")));
  await assertSucceeds(
    setDoc(doc(alice, "users/alice/price_alerts/alert-2"), {
      district: "Sarbet",
      maxPrice: 20000,
      isEnabled: true
    })
  );
  await assertFails(getDoc(doc(bob, "users/alice/price_alerts/alert-1")));
  await assertFails(
    setDoc(doc(bob, "users/alice/price_alerts/alert-bob"), {
      district: "Bole",
      maxPrice: 10000,
      isEnabled: true
    })
  );
  await assertFails(deleteDoc(doc(bob, "users/alice/price_alerts/alert-1")));
});

// CHAT & MESSAGE SECURITY TESTS

test("chat participants can send messages as themselves, but forged senders and outsiders are denied", async () => {
  const renter = userDb("renter-1");
  const outsider = userDb("outsider");

  await assertSucceeds(
    setDoc(doc(renter, "chats/chat-1/messages/msg-1"), {
      senderId: "renter-1",
      text: "Is this available?",
      timestamp: Date.now()
    })
  );
  await assertFails(
    setDoc(doc(renter, "chats/chat-1/messages/msg-forged"), {
      senderId: "owner-1",
      text: "Forged reply",
      timestamp: Date.now()
    })
  );
  await assertFails(getDoc(doc(outsider, "chats/chat-1")));
  await assertFails(getDoc(doc(outsider, "chats/chat-1/messages/msg-1")));
  await assertFails(
    setDoc(doc(outsider, "chats/chat-1/messages/msg-outsider"), {
      senderId: "outsider",
      text: "Spam",
      timestamp: Date.now()
    })
  );
});

// A4: BOOKINGS & PAYMENTS ARE WORKER-ONLY WRITES

test("a renter can read their own booking", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertSucceeds(getDoc(doc(db, "bookings/booking-alice")));
});

test("the owner participant can read the booking", async () => {
  const db = testEnv.authenticatedContext("owner-1").firestore();

  await assertSucceeds(getDoc(doc(db, "bookings/booking-alice")));
});

test("an unrelated user cannot read another user's booking", async () => {
  const db = testEnv.authenticatedContext("bob").firestore();

  await assertFails(getDoc(doc(db, "bookings/booking-alice")));
});

test("an unauthenticated user cannot read a booking", async () => {
  const db = testEnv.unauthenticatedContext().firestore();

  await assertFails(getDoc(doc(db, "bookings/booking-alice")));
});

test("a client cannot create a booking directly", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    setDoc(doc(db, "bookings/booking-client-created"), {
      id: "booking-client-created",
      propertyId: "property-1",
      userId: "alice",
      ownerId: "owner-1",
      status: "CONFIRMED",
      paymentStatus: "SUCCESS",
      totalPrice: 15000
    })
  );
});

test("a client cannot change paymentStatus or status on a booking", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    updateDoc(doc(db, "bookings/booking-alice"), {
      paymentStatus: "SUCCESS"
    })
  );

  await assertFails(
    updateDoc(doc(db, "bookings/booking-alice"), {
      status: "CONFIRMED"
    })
  );
});

test("the owner cannot mark a booking paid from the client", async () => {
  const db = testEnv.authenticatedContext("owner-1").firestore();

  await assertFails(
    updateDoc(doc(db, "bookings/booking-alice"), {
      paymentStatus: "SUCCESS",
      status: "CONFIRMED"
    })
  );
});

test("a participant can read their own payment audit record", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertSucceeds(getDoc(doc(db, "payments/TX-1")));
});

test("an unrelated user cannot read another user's payment record", async () => {
  const db = testEnv.authenticatedContext("bob").firestore();

  await assertFails(getDoc(doc(db, "payments/TX-1")));
});

test("a client cannot create or update a payment record", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    setDoc(doc(db, "payments/TX-CLIENT"), {
      txRef: "TX-CLIENT",
      bookingId: "booking-alice",
      userId: "alice",
      amount: 15000,
      currency: "ETB",
      status: "SUCCESS"
    })
  );

  await assertFails(
    updateDoc(doc(db, "payments/TX-1"), {
      status: "FAILED"
    })
  );
});

// A5: VERIFIED REVIEWS ARE PUBLIC READS, WORKER-ONLY WRITES

test("an unauthenticated visitor can read verified reviews", async () => {
  const db = testEnv.unauthenticatedContext().firestore();

  await assertSucceeds(
    getDoc(doc(db, "properties/property-reviewed/reviews/review-alice"))
  );
});

test("a client cannot create a review directly", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    setDoc(doc(db, "properties/property-reviewed/reviews/review-client"), {
      id: "review-client",
      bookingId: "booking-alice",
      propertyId: "property-reviewed",
      userId: "alice",
      userName: "Alice",
      rating: 5,
      comment: "Self-written review",
      createdAt: Date.now(),
      verified: true
    })
  );
});

test("a client cannot update or delete an existing review", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    updateDoc(doc(db, "properties/property-reviewed/reviews/review-alice"), {
      rating: 1,
      comment: "Edited"
    })
  );

  await assertFails(
    deleteDoc(doc(db, "properties/property-reviewed/reviews/review-alice"))
  );
});

test("the listing owner cannot write reviews for their property", async () => {
  const db = testEnv.authenticatedContext("owner-1").firestore();

  await assertFails(
    setDoc(doc(db, "properties/property-reviewed/reviews/review-owner"), {
      id: "review-owner",
      bookingId: "booking-owner",
      propertyId: "property-reviewed",
      userId: "owner-1",
      rating: 5,
      comment: "Owner review",
      createdAt: Date.now(),
      verified: true
    })
  );
});

test("an owner cannot change the server-maintained rating aggregate", async () => {
  const db = testEnv.authenticatedContext("owner-1").firestore();

  await assertFails(
    updateDoc(doc(db, "properties/property-reviewed"), {
      averageRating: 5.0
    })
  );

  await assertFails(
    updateDoc(doc(db, "properties/property-reviewed"), {
      reviewCount: 99
    })
  );
});

test("a new listing cannot start with a pre-filled rating aggregate", async () => {
  const db = testEnv.authenticatedContext("alice").firestore();

  await assertFails(
    setDoc(doc(db, "properties/property-prefilled"), {
      id: "property-prefilled",
      ownerId: "alice",
      ownerName: "Alice",
      title: "Prefilled rating",
      status: "PENDING",
      averageRating: 4.2,
      reviewCount: 10
    })
  );

  await assertSucceeds(
    setDoc(doc(db, "properties/property-alice-new"), {
      id: "property-alice-new",
      ownerId: "alice",
      ownerName: "Alice",
      title: "Trusted new listing",
      status: "PENDING",
      averageRating: 0,
      reviewCount: 0
    })
  );
});
