ALTER TABLE data_source
    ADD COLUMN source_date date,
    ADD COLUMN minimum_records integer NOT NULL DEFAULT 1 CHECK (minimum_records > 0),
    ADD COLUMN measurements_estimated boolean NOT NULL DEFAULT false;

UPDATE data_source SET
    source_url = 'https://geodaten.graz.at/arcgis/rest/services/OGD/OGD_WFS/MapServer/15/query',
    license = 'CC BY 4.0',
    attribution = 'Stadt Graz – Stadtvermessung, Holding Graz',
    measurements_estimated = true,
    minimum_records = 15000,
    enabled = true
WHERE id = 'GRAZ';

UPDATE data_source SET
    source_url = 'https://data.linz.gv.at/katalog/umwelt/baumkataster/Baumkataster.csv',
    license = 'CC BY 4.0',
    attribution = 'Stadt Linz – data.linz.gv.at',
    minimum_records = 20000,
    enabled = true
WHERE id = 'LINZ';

UPDATE data_source SET
    source_url = 'https://www.data.gv.at/api/hub/search/datasets/df4cc7ae-ead7-49aa-bcb8-b018f169162d',
    license = 'CC BY',
    attribution = 'Stadt Innsbruck – Amt für Grünanlagen, data.gv.at',
    minimum_records = 10000,
    enabled = true
WHERE id = 'INNSBRUCK';
