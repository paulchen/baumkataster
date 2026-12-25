ALTER TABLE import_run ADD COLUMN dry_run boolean NOT NULL DEFAULT false;

UPDATE data_source SET
    source_url = 'https://data.wien.gv.at/daten/geo?service=WFS&request=GetFeature&version=1.1.0&typeName=ogdwien:BAUMKATOGD&srsName=EPSG:4326&outputFormat=json',
    license = 'CC BY 4.0',
    attribution = 'Datenquelle: Stadt Wien – data.wien.gv.at',
    enabled = true
WHERE id = 'WIEN';
