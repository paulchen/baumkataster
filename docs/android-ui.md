# Android interface · M6

The launcher name is **Baumkataster** for all four municipalities. The release
ID is `at.rueckgr.android.baumkataster` from M7B onward. For the development build,
see the [Android guide](../BaumkatasterWien/README.md).

## Start on the map

The map opens immediately, even while the municipality list is loading. A
fresh install shows Austria on OpenStreetMap. A cold launch restores the last
view and background first. With foreground location permission, the app
tries once to centre at tree level on first launch or when reopened after
at least six hours away. A quicker return keeps the view even after a
force-stop. Approximate access is accepted. The app explains the location
request and the information that map requests can reveal before opening
the Android permission dialog. Skipping leaves the current view in place.
The app asks automatically only once. The location button can request
access again. Rotating the screen does not start another lookup.

A denial, disabled services or a 15-second timeout leaves the camera in place
and offers a link to the municipality picker. The location button also lets
the user retry. Moving the map or choosing a destination cancels the lookup,
so a delayed fix cannot interrupt browsing.

## Find a tree without location access

1. Tap a municipality label on the overview or open the picker using the map
   icon at the top left. Selecting a municipality fits its extent. Dismissing
   the picker preserves the view. Home fits Austria again.
2. Pan to an area and tap the **+** beside the zoom prompt. The side controls
   adjust zoom one step at a time. At street level, tap a tree or choose
   **Show list** (**Liste öffnen**). With large text or a narrow window, look
   for the list icon beside the count.
3. The list includes individual trees from every source in the current view,
   even those grouped into clusters on the map. Distances are measured from
   the map centre. Each row shows the common name, or **Unknown tree** if
   missing. Select a row to open details, including the tree ID. Closing
   details returns to the list.
   Choose **Show on map** (**Auf Karte zeigen**) to leave the list and centre
   the highlighted tree above its open details. The map zooms in far enough
   to separate clusters. Closing details now returns to the centred map.
4. Tree details use the tree's municipality ID to look up its name, source
   and licence. If metadata is unavailable, the ID is still shown. The
   information button opens About with all municipal credits, maps and
   imagery, privacy and library notices. The source date is the dataset's
   calendar date. The last successful import is a separate timestamp displayed
   in the device time zone. The map and detail sheet retain the provider link.

Use Tab and Enter to navigate controls. When the map has focus, arrow keys
pan it. The map also exposes four directional accessibility actions. The
list gives each tree a focusable row with its common name, distance and height.
Controls, status messages and labels support German and English. Source
names and supplied planting descriptions retain the municipality's wording.

## What the app remembers

- The app saves the last camera and [background](android-map.md) independently
  of any municipality. Existing M6 records keep their camera and style. The
  old city ID is ignored. The country overview fits the available screen
  again on launch.
- A single last-use timestamp in private preferences determines when to
  request another automatic fix.
- One record in private preferences replaces the previous view. It can cover
  the area of a location fix. The app keeps no sequence of fixes or past views.
  Backup rules exclude the preference file from cloud and device transfer.
  Rotation retains the current selection. Cold launch reloads the view without
  reopening a tree.
- **Clear saved view** in the picker requires confirmation, restores
  OpenStreetMap and fits Austria. It keeps the permission prompt history,
  tile cache and HTTP cache. An invalid camera falls back to Austria and an
  unknown style falls back to OpenStreetMap.

## Data and recovery

The M4 sample lookup has been replaced by real map and list selection.
Incomplete records stay visible. Missing fields are labelled, tree numbers
keep leading zeros and supplied planting text takes precedence over a year.
Height and crown diameter use metres, trunk circumference uses centimetres.
The sheet distinguishes exact values, ranges, single bounds and estimates.
See the [API contract](api.md) for field definitions.

The picker shows pending imports. Refresh there to update municipality
labels, extents and credits. Empty views, zoom limits and
connection errors have separate messages. Retry keeps the camera in place.
A missing tree refreshes the markers once. A tile failure offers a separate
style retry. Changing cities cancels pending requests and discards late results.

About links to the [privacy policy](../PRIVACY.md) and support even
when the registry is unavailable. The [bundled notices](publication.md#software-in-the-apk)
are readable offline.

## Map-first verification · 2026-12-26

Tested locally from the working tree based on `497f2e5`.

- All 35 default tests passed in a separate build. All 37 passed with the
  two local registry tests enabled. Coverage includes delayed fixes,
  permission history, migration of M6 preferences, metadata failure,
  mixed-municipality marker responses and mismatched tree details.
- Debug assembly and unsigned release packaging with a placeholder HTTPS
  URL passed. Lint reported zero errors and the same 23 warnings as M6.
- A fresh installation on the API 37 emulator showed all four municipality
  labels. Denying location left Austria in view with a picker link. A cold
  launch restored the Wien camera without another prompt. Home returned to
  Austria. Selecting Innsbruck and tapping its label brought up tree-level
  data. The detail sheet showed the municipality's own source and licence.
- Precise simulated fixes centred on Graz with 131 trees and Salzburg with
  no trees in view. The Salzburg shortcut opened the picker. Counts depend
  on the local import and device viewport.
- With approximate access alone, the emulator had no enabled network
  provider and returned no fix before timeout. The view stayed in place
  with retry and municipality actions. A Robolectric test delivered an
  approximate fix with fine permission denied. Confirm approximate access
  on a physical device with a working provider before release.

## Original M6 verification · 2026-12-25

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
