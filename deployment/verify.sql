-- Run with psql -X -v ON_ERROR_STOP=1. Compare output before and after restore.
BEGIN ISOLATION LEVEL REPEATABLE READ;
SET LOCAL search_path = baumkataster, public;
SET LOCAL TIME ZONE 'UTC';

SELECT version, script, checksum, success FROM flyway_schema_history ORDER BY installed_rank;
DO $$
BEGIN
    IF EXISTS (SELECT FROM flyway_schema_history WHERE NOT success)
       OR (SELECT count(DISTINCT version) FROM flyway_schema_history
           WHERE version IN ('1', '2', '3', '4')) <> 4 THEN
        RAISE EXCEPTION 'Incomplete Flyway history';
    END IF;
    -- Older V4 archives remain restorable. Check V5 metadata if applied.
    IF EXISTS (SELECT FROM flyway_schema_history WHERE version = '5')
       AND EXISTS (SELECT FROM data_source WHERE id = 'INNSBRUCK' AND license IS DISTINCT FROM 'CC BY 4.0') THEN
        RAISE EXCEPTION 'Incorrect Innsbruck licence after V5';
    END IF;
    IF (SELECT last_value FROM tree_id_seq) < (SELECT max(id) FROM tree)
       OR (SELECT last_value FROM import_run_id_seq) < (SELECT max(id) FROM import_run) THEN
        RAISE EXCEPTION 'Identity sequence behind restored rows';
    END IF;
END $$;

-- Use the Android integration test viewports. Require all four cities.
CREATE TEMP VIEW coverage AS
WITH boxes(city, west, south, east, north) AS (VALUES
    ('WIEN', 16.369, 48.207, 16.377, 48.211),
    ('GRAZ', 15.436, 47.068, 15.442, 47.073),
    ('LINZ', 14.286, 48.301, 14.295, 48.307),
    ('INNSBRUCK', 11.39, 47.265, 11.4, 47.27)
)
SELECT city, enabled, minimum_records, last_successful_import_at, source_date,
       ST_AsText(extent) AS bounds, r.status, r.received_count, r.rejected_count,
       (SELECT count(*) FROM tree WHERE source_id = city) AS trees,
       sample.hits, sample.first_id
FROM boxes
LEFT JOIN data_source d ON d.id = city
LEFT JOIN LATERAL (
    SELECT status, received_count, rejected_count FROM import_run
    WHERE source_id = city AND NOT dry_run ORDER BY id DESC LIMIT 1
) r ON true
CROSS JOIN LATERAL (
    SELECT count(*) AS hits, min(id) AS first_id FROM tree
    WHERE source_id = city AND ST_Intersects(location, ST_MakeEnvelope(west, south, east, north, 4326))
) sample;

SELECT * FROM coverage ORDER BY city;
SELECT source_id, id, external_id, scientific_name, ST_AsText(location)
FROM tree JOIN coverage ON id = first_id ORDER BY source_id;
SELECT source_id, md5(string_agg(json_build_array(id, external_id)::text, ',' ORDER BY id)) AS id_mapping
FROM tree GROUP BY source_id ORDER BY source_id;
SELECT count(*) AS runs, md5(string_agg(row_to_json(r)::text, ',' ORDER BY id)) AS history FROM import_run r;
DO $$
BEGIN
    IF EXISTS (SELECT FROM coverage WHERE enabled IS NOT TRUE OR hits = 0 OR bounds IS NULL
               OR last_successful_import_at IS NULL OR status IS DISTINCT FROM 'succeeded'
               OR received_count < minimum_records OR trees < received_count - rejected_count) THEN
        RAISE EXCEPTION 'Missing coverage or incomplete latest import';
    END IF;
END $$;
ROLLBACK;
