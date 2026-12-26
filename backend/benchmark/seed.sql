-- Disposable benchmark database only. Refuse to mix fixtures with imported data.
BEGIN;
SET search_path = baumkataster, public;
DO $$
BEGIN
    IF EXISTS (SELECT FROM tree) OR EXISTS (SELECT FROM import_run) THEN
        RAISE EXCEPTION 'Expected an empty benchmark database';
    END IF;
END $$;

-- Shuffle physical locations with a fixed seed to avoid unrealistically ordered heap reads.
SELECT setseed(0.42);
INSERT INTO tree (source_id, external_id, location, scientific_name, common_name, height_min_m, height_max_m, raw_data)
SELECT city, i::text,
       ST_SetSRID(ST_Point(x + random() * width, y + random() * height), 4326),
       'Acer', 'Ahorn', 11, 15, jsonb_build_object('description', repeat('x', 350))
FROM (VALUES
    ('WIEN',      240000, 16.25, 48.10, 0.24, 0.20),
    ('GRAZ',       20000, 15.39, 47.02, 0.10, 0.10),
    ('LINZ',       25000, 14.24, 48.25, 0.10, 0.10),
    ('INNSBRUCK',  15000, 11.34, 47.22, 0.10, 0.10)
) AS cities(city, n, x, y, width, height)
CROSS JOIN LATERAL generate_series(1, n) AS i;

UPDATE data_source d SET last_successful_import_at = now(), extent = ST_SetSRID(ST_Envelope(b.box), 4326)
FROM (SELECT source_id, ST_Extent(location)::geometry AS box FROM tree GROUP BY source_id) b
WHERE d.id = b.source_id;
COMMIT;
ANALYZE baumkataster.tree;
ANALYZE baumkataster.data_source;
