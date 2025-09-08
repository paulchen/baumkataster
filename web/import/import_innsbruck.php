<?php

chdir(dirname(__FILE__) . '/../');

require_once('common.php');
require_once('import/Csv.class.php');

$columns = 'BAUM_ID,GATTUNG_ART,STAMMUMFANG,STAMMUMFANG_TXT,BAUMHOEHE,BAUMHOEHE_TXT,KRONENDURCHMESSER,KRONENDURCHMESSER_TXT,BAUMNUMMER,lon,lat,source,outdated';

$url = 'https://www.data.gv.at/katalog/dataset/df4cc7ae-ead7-49aa-bcb8-b018f169162d/resource/47f9c7ac-13c7-4d68-ab6c-97ed58cd3a65/download/staedtischer_baumkataster.csv';
log_info("[Innsbruck] Downloading data from URL: $url");
$data = download_url($url);
if($data === false) {
	$error = 1;
	if($url !== false) {
		log_info("[Innsbruck] Error downloading data");
	}
}
else {
	log_info("[Innsbruck] Parsing data");

	$csv = new Csv();
	$csv->separator = ';';
	$csv->parse_data($data);
	unset($data);

	$columns_array = explode(',', $columns);
	$placeholders = preg_replace('/[^,]+/', '?', $columns);

	$query = "INSERT INTO baumkataster ($columns) VALUES ($placeholders) ON DUPLICATE KEY UPDATE ";
	$query .= implode(', ', array_map(function($column) { return "$column = ?"; }, explode(',', $columns)));

	log_info("[Innsbruck] Importing data");

	foreach($csv->rows as $row) {
		if($row[0] == 'OBJECTID') {
			continue;
		}

		$new = array();
		$new[] = $row[0]; // BAUM_ID
		$new[] = "{$row[3]} ({$row[4]})"; // GATTUNG_ART
		$new[] = 0; // STAMMUMFANG
		$new[] = ''; // STAMMUMFANG_TXT
		$new[] = '0'; // BAUMHOEHE
		$new[] = ''; // BAUMHOEHE_TXT
		$new[] = '0'; // KRONENDURCHMESSER
		$new[] = ''; // KRONENDURCHMESSER_TXT
		$new[] = $row[2]; // BAUMNUMMER
		$new[] = str_replace(',', '.', $row[8]); // lon
		$new[] = str_replace(',', '.', $row[9]); // lat
		$new[] = 'INNSBRUCK'; // source
		$new[] = 0; // outdated

		$columns_count = count($new);
		for($a=0; $a<$columns_count; $a++) {
			$new[] = $new[$a];
		}

		db_query($query, $new);
	}

	log_info("[Innsbruck] Done");
}

