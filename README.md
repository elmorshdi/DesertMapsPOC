# Saudi desert map · Android dashboard demo

Independent Compose app with ID com.demo.desertmaps.dashboard. Install side by side with the earlier demo. The map uses MapLibre Native 11.8.0 and the supplied Protomaps style. No local gazetteer or third-party geocoder is used.

## Run

Use JDK 17, SDK 35 and Gradle 8.9. Run `gradle assembleDebug`. The public source excludes the project ZIP, tiles and credentials. For a private build place the authorized dashboard ZIP at `app/src/main/assets/dashboard.zip` before building, or import it at runtime from الإعدادات. Use the original bundle with desert-style.json, desert-flavor.json, saudi-outline.geojson, sprites and fonts. Do not distribute project assets without permission.

1. Enter the session key in الإعدادات and tap تطبيق. The app calls HTTPS /api/map/config, /api/map/search and /api/map/toponyms on the project host. The key stays in memory and is scoped to that host. No user token is required.
2. In the absence of a remote source, import saudi-arabia.pmtiles from phone storage and optionally saudi-terrain.pmtiles. Local files override remote URLs. Keep free space for a private copy. The app checks v3 header type and offsets while importing. Without a vector archive or a reachable tiles URL the map shows a labeled boundary preview only. The HTTP client uses a disk cache, but cache hits are not guaranteed for range responses. Use the local archive for offline viewing.
3. Search and desert labels always require the backend. Tap نجد to test the viewport at 25.24 N, 46.75 E at zoom 13 without a pin. Search results use the configured kind zoom, not the returned gazetteer zoom. A road bounding box overrides that zoom up to 15.
4. The rectangular camera target limit and a polygon mask are applied together. No separate JS world-copy switch is used. The style has zero-duration transitions and placement transitions disabled.

## Verification

Run `kotlinc app/src/main/java/com/demo/desertmaps/{Rules,DashboardStyle}.kt checks/Contract.kt -classpath json.jar -include-runtime -d contract.jar` in bash with org.json:json:20240303 as json.jar. Run `java -cp contract.jar:json.jar com.demo.desertmaps.ContractKt /path/to/unpacked/dashboard`. This checks fixtures for the ten examples, deduplication, coordinate order, missing names and generated JSON with and without terrain.

Before acceptance use a real Android phone with the live service. For each query in checks/Contract.kt press Enter once, verify the first result and compare the centered pin with the supplied coordinates. Verify zoom, label density near Najd, no duplicates, Arabic shaping, road fit, mask, actual range responses, and a cold restart with local tiles in airplane mode. Fixtures do not validate the live gazetteer, device rendering or performance.
