# Android interface · M6

The launcher name is **Baumkataster** for all four municipalities. The release
ID remains `at.rueckgr.android.baumkatasterwien`. For the development build,
see the [Android guide](../BaumkatasterWien/README.md).

## Find a tree without location access

1. Choose Graz, Innsbruck, Linz or Wien. The first map fits the municipality's
   imported extent. Home returns to that extent. Only the location button
   requests a foreground fix. You can decline and continue browsing.
2. Pan to an area and tap the **+** beside the zoom prompt. The side controls
   adjust zoom one step at a time. At street level, tap a tree or choose
   **Show list** (**Liste öffnen**). With large text or a narrow window, look
   for the list icon beside the count.
3. The list includes individual trees within the current view, even those
   grouped into clusters on the map. Distances are measured from the map
   centre. Select a row to open the same details as a marker. Back dismisses
   details, returns from the list to the map, then returns to the picker.
4. Use the information button on either screen for city credits and licences,
   maps and imagery, privacy and library notices. The active city comes first.
   The source date is the dataset's calendar date. The last successful import
   is a separate timestamp displayed in the device time zone. The map and
   the open detail sheet retain the provider link.

Use Tab and Enter to navigate controls. When the map has focus, arrow keys
pan it. The map also exposes four directional accessibility actions. The
list gives each tree a focusable row with its ID, distance and height.
Controls, status messages and labels support German and English. Source
names and supplied planting descriptions retain the municipality's wording.

## What the app remembers

- First launch shows the city picker. The initial background is OpenStreetMap.
  After the municipality list loads on restart, the app opens the last enabled
  city at the saved centre, zoom and [background](android-map.md). Switching
  city retains the background and fits the new extent.
- One record in private preferences replaces the previous view. It can cover
  the area of a location fix. The app keeps no sequence of fixes or past views.
  Backup rules exclude the preference file from cloud and device transfer.
  Rotation retains the current selection. Cold launch reloads the view without
  reopening a tree.
- **Clear saved view** in the picker requires confirmation and clears the
  city, camera and style. Tile and HTTP caches are separate. A missing city
  returns to the picker, an invalid camera falls back to the extent and an
  unknown style falls back to OpenStreetMap. A temporary registry failure
  preserves the saved view for retry.

## Data and recovery

The M4 sample lookup has been replaced by real map and list selection.
Incomplete records stay visible. Missing fields are labelled, tree numbers
keep leading zeros and supplied planting text takes precedence over a year.
Height and crown diameter use metres, trunk circumference uses centimetres.
The sheet distinguishes exact values, ranges, single bounds and estimates.
See the [API contract](api.md) for field definitions.

A pending first import has its own refresh action. Once the import completes,
refresh updates the map, picker and credits. Empty views, zoom limits and
connection errors have separate messages. Retry keeps the camera in place.
A missing tree refreshes the markers once. A tile failure offers a separate
style retry. Changing cities cancels pending requests and discards late results.

Bundled notices include the Apache 2.0 text and the licences from
[MapLibre Native 12.3.0](https://github.com/maplibre/maplibre-native/blob/android-v12.3.0/LICENSE.md)
and [MapLibre Gestures 0.0.4](https://github.com/maplibre/maplibre-gestures-android/blob/0.0.4/LICENSE.md).

## Verification · 2026-12-25

Tested locally from the working tree based on `c2fb262`.

- Debug assembly and unsigned release packaging with a placeholder HTTPS
  endpoint succeeded. Lint reported zero errors and the same 23 warnings as
  M5. Two AndroidX lifecycle checks were skipped due to incompatible lint APIs.
- All 33 tests passed, including the two opt-in local API tests. Robolectric
  exercised picker keyboard activation, connection recovery, detail retry,
  missing fields, source information, recreation, restoration and reset.
  The UI tests inject camera events in place of native map rendering.
- On the API 37 emulator, a fresh side-by-side installation with location
  denied opened live tree details in all four cities. Examples included
  estimated measurements in Graz, missing measurements in Innsbruck, tree
  number `028n` in Linz and height range 21–25 m in Wien. Checked the
  separate source and import dates in About.
- Force-stopping and relaunching restored the Wien hybrid camera. Checked
  light and dark themes, 160% font scaling, landscape, a two-column picker,
  keyboard navigation and Android accessibility labels.
- Before release, listen through a complete journey with TalkBack and test on
  a physical device near the minimum API level. Hosted CI and signed production
  builds are outside these local checks.
