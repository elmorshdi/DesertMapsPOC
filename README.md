# Desert Maps POC · Android

Fresh installs open an offline sample around Thumamah. No server, font service or first-run download is required for that sample. The initial view is near 25.27, 46.63. Dashed brown lines are tracks, solid brown lines are selected roads and blue lines are watercourses. Locations are indicative only. Do not use this demo for navigation.

## Try it
1. Start in airplane mode. Use بحث محلي to search for وادي الثمامة, آبار الثمامه or Wadi ath Thumamah. Select a result to add a waypoint. Tap عرض الثمامة to recenter. Red lines connect manual points and do not indicate passable roads.
2. Search also works outside the sample. Only point labels are available there until a basemap is loaded. Labels use the device fonts from zoom 8, with collision filtering. Arabic names are selected heuristically from aliases and may be unavailable or inaccurate.
3. Choose Base map to return to the existing OpenFreeMap view. Online search, loading additional OSM features and calculating road routes require connectivity. Verify provider terms before offline tile downloads. Offline demo returns to the bundled sample.
4. No offline routing, rerouting, iOS client or field validation is included. The sample is independent of DesertSA.

## Build and test
Use JDK 17, Android SDK 35, Gradle 8.9. Run `gradle assembleDebug`. The first build downloads the daily [GeoNames Saudi archive](https://download.geonames.org/export/dump/SA.zip). For a reproducible build supply `-PgeoNamesZip=/absolute/path/to/SA.zip` with a retained snapshot. For offline builds also pre-cache Gradle dependencies. The tested archive SHA-256 was c0703c35ecf0924cdf1c6eaccb38a51238731f08774ea540594ee7f6dfd359c5.

Run the standalone Kotlin smoke test with `kotlinc app/src/main/java/com/demo/desertmaps/Gazetteer.kt checks/Check.kt -include-runtime -d check.jar`, then `java -jar check.jar app/build/generated/geoNames/SA.txt`.

## Data and licensing
- [GeoNames](https://www.geonames.org/) Saudi gazetteer, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The app indexes aliases and normalizes spelling locally. Counts can change with each download.
- © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). The derived sample database is available under ODbL in app/src/main/assets/thumamah.geojson.bin. Extract with gzip -dc < thumamah.geojson.bin. Source [Geofabrik GCC](https://download.geofabrik.de/asia/gcc-states.html), gcc-states-261220.osm.pbf. Selected way geometry near 25.15–25.46 N, 46.53–47.09 E, clipped to interior vertex runs, grouped and rounded to 5 decimal places. The database contains 132 highway=track segments, 62 road segments and 1,446 watercourse segments. Counts describe segments, not unique or confirmed routes.
