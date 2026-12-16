# OSMDroid map and property coordinates

## Implementation

- `app/src/main/java/com/renteasy/app/ui/screens/map/OsmMapSupport.kt` creates the OSMDroid
  `MapView`, selects `TileSourceFactory.MAPNIK`, enables multi-touch gestures, and binds
  `onResume`, `onPause`, and `onDetach` to the Compose lifecycle.
- `RentEasyApp` sets the OSMDroid user agent and an app-private tile cache before any map is
  created. No Google Maps SDK, API key, or billing account is used.
- `MapScreen` renders only `APPROVED` and `AVAILABLE` listings. A marker uses the stored
  `latitude`/`longitude`; it never derives a position from the property ID. Selecting a price
  badge opens a preview card, whose **View** button opens property details.
- `AddisAbabaGeo` validates the greater Addis Ababa bounds (`8.8..9.2 N`, `38.6..39.0 E`) and
  resolves old listings without coordinates to a district centroid. Approximate badges begin
  with `~`, and the preview card identifies the approximate district location. A legacy listing
  in an unknown district stays off the map; if no listings can be located, the map displays an
  empty state.
- `PropertyLocationPicker` supports map taps, Android runtime location permission, and current
  location through `LocationManagerCompat` (no Play Services location dependency). **District
  centre** explicitly selects an approximate fallback. New listings always submit a valid
  coordinate pair and either `EXACT` or `APPROXIMATE` precision.
- The Compose `OsmAttribution` label, **© OpenStreetMap contributors**, is placed above the map
  content and below the preview/empty card so it is not obscured by a gradient or card.

Map search filters the already loaded public listings by title, district, address, and category.
This is intentional for the MVP. If the feed grows, replace the full-collection listener with a
backend geohash or bounded latitude/longitude range query, then apply text filtering to that
smaller result set. Marker clustering is also deferred until marker density justifies it.

## District-centroid backfill

The reviewed fallback coordinates are shared conceptually between `AddisAbabaGeo.kt` and
`scripts/backfill-property-coordinates.mjs`:

| District | Latitude | Longitude |
| --- | ---: | ---: |
| Bole | 9.008 | 38.789 |
| Kazanchis | 9.022 | 38.763 |
| Sarbet | 8.995 | 38.735 |
| Piassa | 9.035 | 38.751 |

These are neighbourhood centroids, **not landlord-confirmed addresses**. The map also has a
read-time fallback, so old listings remain usable before the administrative backfill is run.

The script requires Node.js and a Firebase Admin service account available through Application
Default Credentials. Service-account JSON must remain outside the repository. The Admin SDK
bypasses Firestore security rules; only a project administrator should run this one-time task.

```bash
npm install

# Report every proposed change. This mode performs no writes.
GOOGLE_APPLICATION_CREDENTIALS=/secure/path/service-account.json \
  npm run backfill:coordinates -- --project=YOUR_PROJECT_ID

# After reviewing the dry run, apply the same backfill.
GOOGLE_APPLICATION_CREDENTIALS=/secure/path/service-account.json \
  npm run backfill:coordinates -- --project=YOUR_PROJECT_ID --apply
```

The script preserves every document with a valid stored coordinate pair. It fills missing or
incomplete pairs only for the four known districts and always writes
`locationPrecision: "APPROXIMATE"`. Unknown districts and malformed numeric coordinates are
reported for manual review instead of being overwritten. Writes are committed in batches of at
most 450 documents.

## Physical-device verification

Run these checks on a physical device with network access and location services. They are not
covered by JVM unit tests:

1. **Map gestures:** pinch to zoom, pan in every direction, and confirm zoom stays within the
   configured limits. Tap exact and approximate price badges and confirm the correct card opens.
2. **Detail navigation:** tap **View** and verify the selected property's detail page opens.
3. **Attribution:** capture a screenshot in light and dark themes with a selected card, an empty
   state, and search results. Confirm **© OpenStreetMap contributors** is fully visible.
4. **Rotation:** pan and zoom away from the initial position, rotate the device, and verify the
   camera center, zoom, search query, and selected listing survive without a blank map.
5. **Background/foreground:** background the app for at least 30 seconds and resume it. Confirm
   tiles and markers render and gestures still work; repeat after rotation.
6. **Picker:** tap several map positions, including a point outside Addis Ababa, and verify only
   valid points update the pin. Test **District centre** and confirm it is labelled approximate.
7. **Permissions:** test deny, coarse-only, and precise location grants. Also test location
   services disabled and an emulator/device location outside Addis Ababa. Every failure must
   leave manual map selection available.
8. **Legacy/empty data:** open a listing without coordinates in Bole, Kazanchis, Sarbet, and
   Piassa and confirm its approximate pin. Test an unknown district and a feed with no locatable
   approved/available properties to confirm the empty state.

Record the attribution screenshots with the C2 pull request. Do not mark these device checks
complete when only an emulator or JVM tests were used.
