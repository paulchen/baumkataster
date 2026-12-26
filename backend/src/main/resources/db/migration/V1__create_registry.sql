-- PostGIS is installed in public by the database image before Flyway starts.
CREATE TABLE data_source (
    id text PRIMARY KEY,
    name text NOT NULL,
    source_url text,
    license text,
    attribution text,
    enabled boolean NOT NULL DEFAULT false,
    extent geometry(Polygon, 4326),
    last_successful_import_at timestamptz
);

CREATE TABLE tree (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_id text NOT NULL REFERENCES data_source (id),
    external_id text NOT NULL CHECK (btrim(external_id) <> ''),
    scientific_name text,
    common_name text,
    planting_year integer CHECK (planting_year > 0),
    planting_year_text text,
    height_min_m numeric CHECK (height_min_m >= 0),
    height_max_m numeric CHECK (height_max_m >= 0),
    crown_diameter_min_m numeric CHECK (crown_diameter_min_m >= 0),
    crown_diameter_max_m numeric CHECK (crown_diameter_max_m >= 0),
    trunk_circumference_cm numeric CHECK (trunk_circumference_cm >= 0),
    tree_number text,
    location geometry(Point, 4326) NOT NULL,
    raw_data jsonb,
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (source_id, external_id),
    CHECK (height_min_m <= height_max_m),
    CHECK (crown_diameter_min_m <= crown_diameter_max_m),
    CHECK (NOT ST_IsEmpty(location) AND ST_X(location) BETWEEN -180 AND 180
        AND ST_Y(location) BETWEEN -90 AND 90)
);

CREATE INDEX tree_location_idx ON tree USING gist (location);

CREATE TABLE import_run (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_id text NOT NULL REFERENCES data_source (id),
    started_at timestamptz NOT NULL DEFAULT now(),
    finished_at timestamptz,
    status text NOT NULL CHECK (status IN ('running', 'succeeded', 'failed')),
    received_count integer NOT NULL DEFAULT 0 CHECK (received_count >= 0),
    inserted_count integer NOT NULL DEFAULT 0 CHECK (inserted_count >= 0),
    updated_count integer NOT NULL DEFAULT 0 CHECK (updated_count >= 0),
    removed_count integer NOT NULL DEFAULT 0 CHECK (removed_count >= 0),
    rejected_count integer NOT NULL DEFAULT 0 CHECK (rejected_count >= 0),
    error_details text,
    CHECK (finished_at >= started_at),
    CHECK ((status = 'running') = (finished_at IS NULL))
);

CREATE UNIQUE INDEX one_running_import_per_source ON import_run (source_id)
    WHERE status = 'running';
