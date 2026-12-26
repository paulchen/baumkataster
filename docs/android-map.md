# Android map · M5

## Using the map

Follow the [Android setup](../BaumkatasterWien/README.md). The map opens on
Austria or the last saved view. With foreground permission it tries to
locate the user on first launch or after at least six hours away. Home
restores the country overview. A blue dot marks the last successful fix in this
session. It stays in place as you browse. Tap the crosshair to refresh it and
recentre the map. Pan, pinch or use + and − to browse without location.

Zoomed out, the map shows a selectable label at the centre of each imported
municipality's extent. Labels are rendered locally. Tap a label to frame the
municipality or choose one from the picker using the map icon. Tap the label
again at city scale to zoom to tree level. A single point gets padding and
cities without data get fallback bounds in the picker. These are navigation shortcuts. The camera determines
which trees are visible.

Use the layers button at the top right to change the background or see the
height legend. Tap a group to zoom in, a tree to load its details, or an empty
spot to clear the selection. Counts ending in + are lower bounds. Back closes
the details first.
Rotation preserves the camera, selected background and tree. The [M6 interface](android-ui.md)
also remembers the last view across launches and offers a list of visible trees.

## Provider decision

The development budget is **€0 in tile fees**. MapLibre Native Android 12.3.0
renders HTTPS raster tiles directly. No map credential, commercial subscription,
external fonts or sprite server is needed. The style is generated locally in
`MapStyle.kt`. Cluster icons are drawn locally. The map can be used without
Google Play Services or a Google Maps key. The owner confirmed the old app
was never distributed. No credentials were revoked.

| Menu option | Tile sources in drawing order | Coverage |
| --- | --- | --- |
| OpenStreetMap | Standard raster, XYZ z/x/y | Worldwide |
| basemap.at · Karte | geolandbasemap | Austria |
| basemap.at · Orthofoto | bmaporthofoto30cm | Austria |
| basemap.at · Hybrid | bmaporthofoto30cm, bmapoverlay | Austria |
| basemap.at · Gelände | bmapgelaende, bmapoverlay | Austria |

The legacy street, terrain and hybrid modes have counterparts. Aerial
orthophotography replaces satellite imagery. The Austrian layers use the
[official WMTS templates](https://maps.wien.gv.at/basemap/1.0.0/WMTSCapabilities.xml)
with Web Mercator matrix, row, column (z/y/x). The relief source ends at
level 17. Zooming further enlarges existing imagery.

- [OSM standard tiles](https://operations.osmfoundation.org/policies/tiles/)
  are a shared service without guaranteed availability or a reserved quota.
  Display the linked [contributor credit](https://www.openstreetmap.org/copyright).
  Use the app-specific User-Agent with the project URL. MapLibre handles
  ordinary tile caching. Zoom prefetch is disabled. No bulk download, offline
  packs or background tile harvesting.
- [basemap.at terms](https://basemap.at/) cover the online products
  under CC BY 4.0, including [orthophotography](https://basemap.at/orthofoto/)
  and [the overlay](https://basemap.at/overlay/). Show the linked
  “Grundkarte: basemap.at” credit for those backgrounds. No uptime guarantee
  or dedicated request quota is assumed. The app does not download the
  separately published offline products. Hybrid and terrain require two
  layers of tile requests.
- A self-hosted OSM renderer could offer control over capacity, logging,
  styles and offline distribution. It requires a separately sourced data
  extract, updates, storage, rendering, monitoring and a hosting budget.
  A hosted commercial alternative would require a provider agreement and
  usage estimate. Neither is provisioned in M5.
- Review the [tile demand estimate and terms](publication.md#map-demand-and-notices)
  against test device traffic before promotion. Switch to a suitable contracted or
  self-hosted service if the public services cannot accommodate expected use.
  Do not assume service to a large audience is covered by the development setup.
- Both public services see the requesting IP and tile coordinates. The registry
  receives the viewport and selected IDs. Recentering on a location can reveal
  the area of that location in these requests. No background permission or
  persistent location history is requested. Include provider and cache
  disclosures in the release privacy information.

## Viewport and tree handling

`TreeMapStore` belongs to the activity ViewModel. The native map and lifecycle
observer belong to the Compose view. After 250 ms of camera idle, the app
requests the exact visible bounds in west, south, east, north order. MapLibre
zoom 15 with a 512-pixel world tile corresponds to the old 256-pixel zoom 16.
Identical bounds are skipped. Movement cancels pending calls and cancelled
jobs cannot publish stale results. While a new viewport loads, trees from
the previous viewport stay visible and tappable where the two areas overlap.
The count and nearby list wait for the new result. A 422 response prompts
the user to zoom in before client-side clustering can begin.

MapLibre clusters visible points through level 16 and shows individual trees
from level 17 onward. At level 15, tree markers
replace the municipality labels. Rendering, clustering, counts and the list
use every tree returned for the viewport. The app checks each detail response
against the marker's server ID and municipality ID. IDs travel in GeoJSON as
strings and convert back to Kotlin Long on selection. Height classes use 5 m and 15 m inclusive upper bounds, the
midpoint of closed ranges, a supplied bound for open ranges, and grey for
unknown values. Selecting a tree performs one detail lookup without moving
the camera. A missing tree triggers one marker refresh. A background change
rebuilds the raster and tree layers from the existing data.

## M5 validation

Tested in the working tree based on `5cb8d22`. Debug assembly, lint and
unsigned release packaging with a placeholder HTTPS URL succeeded. All
23 tests passed, including both optional local tests. Lint reported zero
errors and 23 warnings, including two skipped AndroidX lifecycle checks
due to incompatible lint APIs. The release manifest contains no Google
Maps key or background location permission.

- Local API and emulator (API 37, 2026-12-25) showed trees in all four
  municipalities. Sample viewport counts were Graz 347, Innsbruck 207,
  Linz 63 and Wien 473. These numbers depend on the camera and local imports.
- In Graz, tapped a group, selected a tree and switched across the five
  styles. The selected tree and camera remained in place. Rotated to
  landscape and back, denied location and continued browsing. Sampled app
  PSS around 115–121 MiB while switching maps and cities. This is a short
  smoke check, not a sustained memory test.
- In Wien, panned rapidly, disconnected the ADB tunnel long enough for the
  previous HTTP connection to expire and panned again. After the error,
  restoring the tunnel and tapping retry loaded 348 markers in place.
- Unit tests cover duplicate bounds, cancelled and late requests, empty
  results, oversized views, disappearing trees, mixed sources, exact IDs,
  a synthetic 5,000-point collection, thresholds and style layer order.
  Run the [Android checks](../BaumkatasterWien/README.md#build-and-test)
  and optionally the local integration tests.
- Further device checks include granting approximate and precise location,
  disabled services, a tile-provider outage, extended memory profiling and
  lower-end hardware. Test the production endpoint and signed artifacts in M7.
