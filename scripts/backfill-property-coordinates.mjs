#!/usr/bin/env node

/**
 * One-time, administrator-run Firestore backfill for legacy property documents.
 *
 * Dry run (writes nothing):
 *   GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
 *     npm run backfill:coordinates -- --project=your-project-id
 *
 * Apply after reviewing the dry-run output:
 *   npm run backfill:coordinates -- --project=your-project-id --apply
 *
 * Never commit service-account JSON. The Admin SDK bypasses Firestore rules, so this script must
 * only be run by a project administrator. Existing valid coordinates are never overwritten.
 */

const CENTROIDS = new Map([
  ["bole", { latitude: 9.008, longitude: 38.789 }],
  ["kazanchis", { latitude: 9.022, longitude: 38.763 }],
  ["sarbet", { latitude: 8.995, longitude: 38.735 }],
  ["piassa", { latitude: 9.035, longitude: 38.751 }],
]);
const MAX_BATCH_SIZE = 450;

function parseArguments(argv) {
  const options = { apply: false, projectId: undefined };
  for (const argument of argv) {
    if (argument === "--apply") {
      options.apply = true;
    } else if (argument.startsWith("--project=")) {
      options.projectId = argument.slice("--project=".length).trim();
    } else if (argument === "--help" || argument === "-h") {
      options.help = true;
    } else {
      throw new Error(`Unknown argument: ${argument}`);
    }
  }
  return options;
}

function printUsage() {
  console.log("Usage: npm run backfill:coordinates -- [--project=PROJECT_ID] [--apply]");
  console.log("Without --apply this only reports changes; it never writes to Firestore.");
}

function centroidForDistrict(district) {
  const normalized = typeof district === "string"
    ? district.trim().toLowerCase()
    : "";
  if (!normalized) return null;
  for (const [name, coordinate] of CENTROIDS) {
    if (normalized === name || normalized.includes(name)) return coordinate;
  }
  return null;
}

function hasValidStoredCoordinates(data) {
  return Number.isFinite(data.latitude) && Number.isFinite(data.longitude);
}

function hasInvalidStoredCoordinates(data) {
  return (data.latitude != null && !Number.isFinite(data.latitude)) ||
    (data.longitude != null && !Number.isFinite(data.longitude));
}

async function main() {
  const options = parseArguments(process.argv.slice(2));
  if (options.help) {
    printUsage();
    return;
  }

  // Load Admin only for a real run so --help also works before npm install.
  const { applicationDefault, initializeApp } = await import("firebase-admin/app");
  const { getFirestore } = await import("firebase-admin/firestore");
  const app = initializeApp({
    credential: applicationDefault(),
    ...(options.projectId ? { projectId: options.projectId } : {}),
  });

  try {
    const firestore = getFirestore(app);
    const snapshot = await firestore.collection("properties").get();
    const changes = [];
    let preserved = 0;
    let skippedUnknownDistrict = 0;
    let skippedInvalidCoordinates = 0;

    for (const document of snapshot.docs) {
      const data = document.data();
      if (hasValidStoredCoordinates(data)) {
        preserved += 1;
        continue;
      }
      if (hasInvalidStoredCoordinates(data)) {
        skippedInvalidCoordinates += 1;
        console.warn(`SKIP ${document.id}: invalid stored latitude/longitude; review manually.`);
        continue;
      }

      const centroid = centroidForDistrict(data.district);
      if (!centroid) {
        skippedUnknownDistrict += 1;
        console.warn(`SKIP ${document.id}: no centroid for district ${JSON.stringify(data.district)}.`);
        continue;
      }

      changes.push({
        id: document.id,
        reference: document.ref,
        district: data.district,
        update: {
          ...centroid,
          // A centroid is not a landlord-confirmed location, even if a legacy field said EXACT.
          locationPrecision: "APPROXIMATE",
        },
      });
    }

    for (const change of changes) {
      const { latitude, longitude } = change.update;
      console.log(
        `${options.apply ? "UPDATE" : "DRY RUN"} ${change.id}: ` +
          `${JSON.stringify(change.district)} -> ${latitude}, ${longitude} (APPROXIMATE)`,
      );
    }

    if (options.apply) {
      for (let offset = 0; offset < changes.length; offset += MAX_BATCH_SIZE) {
        const chunk = changes.slice(offset, offset + MAX_BATCH_SIZE);
        const batch = firestore.batch();
        for (const change of chunk) batch.update(change.reference, change.update);
        await batch.commit();
        console.log(`Committed ${Math.min(offset + chunk.length, changes.length)}/${changes.length}.`);
      }
    }

    console.log("\nBackfill summary");
    console.log(`  Documents scanned:             ${snapshot.size}`);
    console.log(`  Valid pins preserved:          ${preserved}`);
    console.log(`  ${options.apply ? "Documents updated:" : "Documents ready to update:"} ${changes.length}`);
    console.log(`  Unknown districts skipped:     ${skippedUnknownDistrict}`);
    console.log(`  Invalid coordinates skipped:   ${skippedInvalidCoordinates}`);
    if (!options.apply) console.log("  No writes performed. Re-run with --apply to commit.");
  } finally {
    await app.delete();
  }
}

main().catch((error) => {
  console.error(`Backfill failed: ${error.message}`);
  process.exitCode = 1;
});
