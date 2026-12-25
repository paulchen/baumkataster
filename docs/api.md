# Registry API v1

The read-only API uses JSON. Start the [backend](../README.md#start-locally)
and set the base URL in your shell. Adjust the port if you changed `BACKEND_PORT`.

```sh
base=http://127.0.0.1:8080/api/v1
```

| Request | Result |
| --- | --- |
| `GET /municipalities` | All enabled municipalities, ordered by ID |
| `GET /municipalities/{id}` | One municipality, including coverage and import dates |
| `GET /trees?bbox=west,south,east,north` | Map markers from all enabled municipalities, ordered by tree ID |
| `GET /trees/{id}` | Normalized details for a selected marker |

The [Swagger UI](http://127.0.0.1:8080/swagger-ui.html) lets you try each
request. Springdoc generates the OpenAPI 3.1 document at
[`/v3/api-docs`](http://127.0.0.1:8080/v3/api-docs). The `maxItems` value
on `TreeList.trees` reflects the running server's marker limit.

An ordinary successful request returns HTTP 200 with `application/json`.
Examples below use a synthetic tree. IDs and results depend on the local database.

## Map markers

```sh
curl -fsS "$base/trees?bbox=16.369,48.207,16.377,48.211"
```

Pass exactly one `bbox` with four comma-separated WGS84 coordinates in
decimal degrees. **Longitude comes first** at both corners. The PHP client
sends latitude first, so swap the coordinates in each pair when migrating.

- West and east must lie within −180 to 180, with west less than east.
- South and north must lie within −90 to 90, with south less than north.
- Points on the edges are included. Split a viewport crossing the
  antimeridian into two requests.

```json
{
  "trees": [
    {
      "id": 1,
      "municipalityId": "WIEN",
      "longitude": 16.373,
      "latitude": 48.208,
      "heightMinM": 11,
      "heightMaxM": 15,
      "commonName": "Ahorn"
    }
  ]
}
```

Each marker includes the municipality’s common name for the tree in
`commonName`, or `null` if unknown. Clients can list names without requesting
individual tree details.

An empty view returns `{"trees":[]}`. This can happen while the
[initial import](imports.md#initial-import) is still running. A view above
the configured limit (5,000 trees by default) returns HTTP 422. Ask the user to zoom in before
requesting markers again. Successful responses include every matching point.

## Reusing responses

All four routes return a weak `ETag` and `Cache-Control: no-cache`.
Clients can store the body and must revalidate it before reuse. Send the
tag verbatim in `If-None-Match` on a subsequent request to the same URL.
On HTTP 304, reuse the stored body. On HTTP 200, replace both the body
and the tag. A change to another tree outside a viewport need not change
the tag for that viewport.

```sh
tag=$(curl -fsS -D - -o /dev/null "$base/municipalities" | tr -d '\r' | awk 'tolower($1)=="etag:" {print $2}')
curl -i -H "If-None-Match: $tag" "$base/municipalities"
```

Clients that accept gzip can receive compressed JSON for larger responses.
Use `curl --compressed` to request and decode it. See the
[performance guide](performance.md) for server cache behaviour.

## Tree details

Use the positive 64-bit `id` from a marker. An existing tree keeps this ID
across updates in the same database. Municipal tree numbers can contain
leading zeros and letters and may repeat.

```sh
curl -fsS "$base/trees/1"
```

```json
{
  "id": 1,
  "municipalityId": "WIEN",
  "longitude": 16.373,
  "latitude": 48.208,
  "scientificName": "Acer",
  "commonName": "Ahorn",
  "treeNumber": "007",
  "plantingYear": 1985,
  "plantingYearText": null,
  "heightMinM": 11,
  "heightMaxM": 15,
  "crownDiameterMinM": null,
  "crownDiameterMaxM": null,
  "trunkCircumferenceCm": 125.5,
  "measurementsEstimated": false,
  "updatedAt": "2026-12-04T09:09:10Z"
}
```

- Unknown values are `null`. `plantingYearText` preserves additional planting
  information such as a date or approximate year where supplied.
- Height and crown diameter use metres. Equal bounds represent a single
  value. A minimum with a null maximum represents an open-ended range.
  Trunk circumference uses centimetres. Measurements may contain decimals.
- `measurementsEstimated` flags sources that describe their sizes as
  estimates. See the [source notes](imports.md#municipal-sources).
- `updatedAt` is the UTC timestamp of the last stored change to this tree.
  Reimporting an unchanged tree preserves it.

## Municipality metadata

```sh
curl -fsS "$base/municipalities"
curl -fsS "$base/municipalities/WIEN"
```

The list wraps the following objects in a `municipalities` array. The
individual endpoint accepts case-insensitive IDs. Current IDs are `GRAZ`,
`INNSBRUCK`, `LINZ` and `WIEN`.

```json
{
  "id": "WIEN",
  "name": "Wien",
  "extent": {"west": 16.373, "south": 48.208, "east": 16.373, "north": 48.208},
  "sourceDate": null,
  "lastSuccessfulImportAt": "2026-12-04T09:09:11Z",
  "measurementsEstimated": false,
  "attribution": "Datenquelle: Stadt Wien – data.wien.gv.at",
  "license": "CC BY 4.0"
}
```

`extent` encloses the imported trees and can be a single point. Add padding
before using it as a map viewport. `sourceDate` is the source snapshot date
when available. `lastSuccessfulImportAt` is the UTC time of the last
successful import into this database. Before that first import, all three
fields are null. Dry runs and failed imports leave them unchanged.

## Errors

Use the HTTP status to handle errors. The human-readable text can change.

| Status | Meaning |
| --- | --- |
| 400 | Missing, repeated or invalid bounding box, or invalid tree ID |
| 404 | Unknown tree or municipality, including records from disabled sources |
| 422 | Too many markers for one view |

These errors return `application/problem+json`. For example, a missing tree returns

```json
{"status": 404, "title": "Not Found", "detail": "Tree not found."}
```
