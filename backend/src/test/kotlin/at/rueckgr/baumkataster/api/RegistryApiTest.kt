package at.rueckgr.baumkataster.api

import at.rueckgr.baumkataster.PostgisTest
import at.rueckgr.baumkataster.importer.ImportService
import at.rueckgr.baumkataster.importer.ImportedTree
import at.rueckgr.baumkataster.importer.Location
import at.rueckgr.baumkataster.importer.Snapshot
import at.rueckgr.baumkataster.importer.TreeImporter
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.LocalDate

class RegistryApiTest : PostgisTest() {
    @LocalServerPort
    private var port = 0
    private val client = HttpClient.newHttpClient()
    private val json = JsonMapper.shared()

    @BeforeEach
    fun reset() {
        jdbc.execute("TRUNCATE tree, import_run RESTART IDENTITY")
        jdbc.update("UPDATE data_source SET enabled=true, extent=NULL, source_date=NULL, last_successful_import_at=NULL")
    }

    @Test
    fun `a real import publishes trees and extent together while a preview stays invisible`() {
        val feed = object : TreeImporter {
            override val sourceId = "WIEN"
            override fun read(source: URI, consume: (ImportedTree) -> Unit): Snapshot {
                val tree = ImportedTree(
                    "a", Location(16.36, 48.20), "Acer", "Ahorn", 1985, null, null, null, null, null, "{}",
                )
                consume(tree)
                consume(tree.copy(externalId = "b", location = Location(16.38, 48.22)))
                return Snapshot(2, LocalDate.of(2026, 12, 1))
            }
        }
        val importer = ImportService(jdbc.dataSource!!, listOf(feed), 0.1, 0.01)
        val path = "trees?bbox=16.36,48.20,16.38,48.22"
        importer.run("WIEN", dryRun = true)
        assertThat(get(path).path("trees").size()).isZero()
        assertThat(get("municipalities/WIEN").path("lastSuccessfulImportAt").isNull).isTrue()

        importer.run("WIEN")
        val city = get("municipalities/WIEN")
        assertThat(city.path("extent")).isEqualTo(json.readTree(
            """{"west":16.36,"south":48.2,"east":16.38,"north":48.22}""",
        ))
        assertThat(city.path("lastSuccessfulImportAt").asString("")).endsWith("Z")
        assertThat(city.path("sourceDate").asString()).isEqualTo("2026-12-01")
        val markers = get(path).path("trees")
        assertThat(markers.size()).isEqualTo(2)
        assertThat(markers.path(0).path("commonName").asString()).isEqualTo("Ahorn")
        val id = markers.path(0).path("id").asLong()
        assertThat(get("trees/$id").path("commonName").asString()).isEqualTo("Ahorn")
    }

    @AfterEach
    fun closeClient() = client.close()

    private fun request(path: String, etag: String? = null): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port/$path"))
            .header("Accept", "application/json")
        if (etag != null) request.header("If-None-Match", etag)
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun get(path: String, status: Int = 200): JsonNode {
        val response = request("api/v1/$path")
        assertThat(response.statusCode()).describedAs("GET $path").isEqualTo(status)
        val type = response.headers().firstValue("Content-Type").orElse("")
        val body = json.readTree(response.body())
        if (status == 200) {
            assertThat(type).startsWith("application/json")
        } else {
            assertThat(type).startsWith("application/problem+json")
            assertThat(body.path("status").asInt()).isEqualTo(status)
            assertThat(body.path("title").asString("")).isNotBlank()
            assertThat(body.path("detail").asString("")).isNotBlank()
        }
        return body
    }

    @Test
    fun `OpenAPI documents only registry routes with their JSON types and errors`() {
        val response = request("v3/api-docs")
        assertThat(response.statusCode()).isEqualTo(200)
        val spec = json.readTree(response.body())
        val paths = spec.path("paths")
        val schemas = mapOf(
            "trees" to "TreeList", "trees/{id}" to "TreeDetails",
            "municipalities" to "MunicipalityList", "municipalities/{id}" to "Municipality",
        )
        assertThat(paths.size()).isEqualTo(schemas.size)
        for ((path, model) in schemas) {
            val responses = paths.path("/api/v1/$path").at("/get/responses")
            assertThat(responses.at("/200/content/application~1json/schema/\$ref").asString())
                .isEqualTo("#/components/schemas/$model")
            assertThat(responses.has("304")).isTrue()
            assertThat(responses.at("/200/headers").has("ETag")).isTrue()
        }
        assertThat(spec.at("/components/schemas/TreeList/properties/trees/maxItems").asInt()).isEqualTo(5000)
        val markers = paths.path("/api/v1/trees").path("get")
        assertThat(markers.at("/parameters/0/name").asString()).isEqualTo("bbox")
        assertThat(markers.at("/parameters/0/required").asBoolean()).isTrue()
        assertThat(markers.at("/responses/422/content").has("application/problem+json")).isTrue()
        assertThat(spec.at("/components/schemas/TreeMarker/properties/heightMinM/type").values().map { it.asString() })
            .containsExactlyInAnyOrder("number", "null")
    }

    @Test
    fun `all four resources support HTTP revalidation and return no body on a match`() {
        jdbc.update("INSERT INTO tree(source_id,external_id,location) VALUES ('WIEN','a','SRID=4326;POINT(16.37 48.21)')")
        for (path in listOf("trees?bbox=16,48,17,49", "trees/1", "municipalities", "municipalities/WIEN")) {
            val response = request("api/v1/$path")
            val tag = response.headers().firstValue("ETag").orElseThrow()
            assertThat(tag).startsWith("W/")
            assertThat(response.headers().firstValue("Cache-Control").orElseThrow()).contains("no-cache")
            val checked = request("api/v1/$path", tag)
            assertThat(checked.statusCode()).isEqualTo(304)
            assertThat(checked.body()).isEmpty()
            assertThat(checked.headers().firstValue("ETag").orElseThrow()).isEqualTo(tag)
        }
    }

    @Test
    fun `map cache follows committed snapshots and enabled cities across database sessions`() {
        jdbc.update("INSERT INTO tree(source_id,external_id,location) VALUES ('WIEN','a','SRID=4326;POINT(16.37 48.21)')")
        jdbc.update("UPDATE data_source SET last_successful_import_at=now()")
        val path = "api/v1/trees?bbox=16,48,17,49"
        val first = request(path)
        val tag = first.headers().firstValue("ETag").orElseThrow()
        assertThat(request(path, tag).statusCode()).isEqualTo(304)
        jdbc.update("UPDATE tree SET height_min_m=7 WHERE id=1")
        jdbc.update("UPDATE data_source SET last_successful_import_at=now() WHERE id='WIEN'")
        val changed = request(path, tag)
        assertThat(changed.statusCode()).isEqualTo(200)
        assertThat(json.readTree(changed.body()).at("/trees/0/heightMinM").asInt()).isEqualTo(7)
        jdbc.update("UPDATE data_source SET enabled=false WHERE id='WIEN'")
        assertThat(get("trees?bbox=16,48,17,49").path("trees").size()).isZero()
    }

    @Test
    fun `markers use longitude first and include both edges but exclude nearby outside points`() {
        jdbc.update(
            """
            INSERT INTO tree (source_id, external_id, location, height_min_m, height_max_m) VALUES
                ('WIEN', 'a', 'SRID=4326;POINT(16.36 48.20)', 5.75, 5.75),
                ('WIEN', 'b', 'SRID=4326;POINT(16.38 48.22)', 30, NULL),
                ('WIEN', 'c', 'SRID=4326;POINT(16.38000001 48.21)', NULL, NULL),
                ('GRAZ', 'a', 'SRID=4326;POINT(15.44 47.07)', NULL, NULL)
            """,
        )
        val result = get("trees?bbox=16.36,48.20,16.38,48.22")
        assertThat(result).isEqualTo(json.readTree(
            """
            {"trees":[
                {"id":1,"municipalityId":"WIEN","longitude":16.36,"latitude":48.2,"heightMinM":5.75,"heightMaxM":5.75,"commonName":null},
                {"id":2,"municipalityId":"WIEN","longitude":16.38,"latitude":48.22,"heightMinM":30,"heightMaxM":null,"commonName":null}
            ]}
            """,
        ))
        assertThat(get("trees?bbox=48.20,16.36,48.22,16.38")).isEqualTo(json.readTree("""{"trees":[]}"""))
        val all = get("trees?bbox=-180,-90,180,90").path("trees")
        assertThat(all.size()).isEqualTo(4)
        assertThat(all.path(3).path("municipalityId").asString()).isEqualTo("GRAZ")
    }

    @Test
    fun `tree details expose normalized measurements and preserve unknown values and large IDs`() {
        jdbc.update(
            """
            INSERT INTO tree (id, source_id, external_id, location, scientific_name, common_name, tree_number,
                              planting_year, planting_year_text, height_min_m, height_max_m, crown_diameter_min_m,
                              crown_diameter_max_m, trunk_circumference_cm, updated_at, raw_data)
            OVERRIDING SYSTEM VALUE VALUES
                (4294967296, 'GRAZ', '42', 'SRID=4326;POINT(15.44 47.07)', 'Acer', 'Ahorn', '001a',
                 1980, 'ca. 1980', 5.75, 5.75, 3.5, 3.5, 123.25, '2026-03-01 10:00:00+01', '{"internal":1}')
            """,
        )
        val id = get("trees?bbox=15,47,16,48").path("trees").path(0).path("id").asLong()
        assertThat(id).isEqualTo(4294967296L)
        assertThat(get("trees/$id")).isEqualTo(json.readTree(
            """
            {
              "id":4294967296,"municipalityId":"GRAZ","longitude":15.44,"latitude":47.07,
              "scientificName":"Acer","commonName":"Ahorn","treeNumber":"001a",
              "plantingYear":1980,"plantingYearText":"ca. 1980","heightMinM":5.75,"heightMaxM":5.75,
              "crownDiameterMinM":3.5,"crownDiameterMaxM":3.5,"trunkCircumferenceCm":123.25,
              "measurementsEstimated":true,"updatedAt":"2026-03-01T09:00:00Z"
            }
            """,
        ))
        jdbc.update("INSERT INTO tree(source_id,external_id,location) VALUES ('LINZ','42','SRID=4326;POINT(14.3 48.3)')")
        val sparse = get("trees/1")
        for (field in listOf("plantingYear", "treeNumber", "heightMinM", "commonName", "trunkCircumferenceCm")) {
            assertThat(sparse.path(field).isNull).describedAs(field).isTrue()
        }
    }

    @Test
    fun `municipality metadata is available before import and reflects the last successful snapshot`() {
        val cities = get("municipalities").path("municipalities")
        assertThat(cities.values().map { it.path("id").asString() }).containsExactly("GRAZ", "INNSBRUCK", "LINZ", "WIEN")
        val linz = get("municipalities/linz")
        assertThat(linz).isEqualTo(cities.path(2))
        for (field in listOf("extent", "sourceDate", "lastSuccessfulImportAt")) {
            assertThat(linz.path(field).isNull).isTrue()
        }
        jdbc.update(
            """
            UPDATE data_source SET extent=ST_MakeEnvelope(14.2,48.2,14.4,48.4,4326),
                source_date='2026-07-01', last_successful_import_at='2026-07-04 10:09:00+02'
            WHERE id='LINZ'
            """,
        )
        assertThat(get("municipalities/LINZ")).isEqualTo(json.readTree(
            """
            {
              "id":"LINZ","name":"Linz","attribution":"Stadt Linz – data.linz.gv.at","license":"CC BY 4.0",
              "extent":{"west":14.2,"south":48.2,"east":14.4,"north":48.4},
              "sourceDate":"2026-07-01","lastSuccessfulImportAt":"2026-07-04T08:09:00Z","measurementsEstimated":false
            }
            """,
        ))
    }

    @Test
    fun `disabled municipalities and their trees are hidden from all four routes`() {
        jdbc.update("INSERT INTO tree(source_id,external_id,location) VALUES ('WIEN','a','SRID=4326;POINT(16.37 48.21)')")
        jdbc.update("UPDATE data_source SET enabled=false WHERE id='WIEN'")
        assertThat(get("municipalities").path("municipalities").values().map { it.path("id").asString() })
            .containsExactly("GRAZ", "INNSBRUCK", "LINZ")
        assertThat(get("trees?bbox=16,48,17,49").path("trees").size()).isZero()
        get("municipalities/WIEN", 404)
        get("trees/1", 404)
    }

    @Test
    fun `missing malformed nonfinite reversed and repeated boxes return problem details`() {
        get("trees", 400)
        for (box in listOf(
            "", "1,2,3", "1,2,,4", "1,2,3,4,5", "1,2,3,4&bbox=1,2,3,4", "one,2,3,4",
            "NaN,2,3,4", "1,-Infinity,3,4", "1,2,3,1e999", "0x1p0,2,3,4",
            "-181,0,1,1", "0,-91,1,1", "0,0,181,1", "0,0,1,91",
            "1,0,1,1", "0,1,1,1", "10,0,-10,1", "0,10,1,-10",
        )) {
            assertThat(get("trees?bbox=$box", 400).path("detail").asString()).contains("bbox")
        }
    }

    @Test
    fun `malformed IDs are distinct from missing resources`() {
        for (id in listOf("0", "-1", "abc", "1.5", "9223372036854775808")) get("trees/$id", 400)
        get("trees/42", 404)
        get("municipalities/UNKNOWN", 404)
    }

    @Test
    fun `large queries ask the client to zoom in without silently dropping markers`() {
        jdbc.update(
            """
            INSERT INTO tree (source_id, external_id, location)
            SELECT 'WIEN', i::text, 'SRID=4326;POINT(16.37 48.21)'::geometry FROM generate_series(1,5000) i
            """,
        )
        val path = "trees?bbox=16,48,17,49"
        assertThat(get(path).path("trees").size()).isEqualTo(5000)
        jdbc.update("INSERT INTO tree(source_id,external_id,location) VALUES ('WIEN','a','SRID=4326;POINT(16.37 48.21)')")
        jdbc.update("UPDATE data_source SET last_successful_import_at=now() WHERE id='WIEN'")
        assertThat(get(path, 422).path("detail").asString()).contains("Zoom in")
        get(path, 422)
        jdbc.update("UPDATE data_source SET enabled=false WHERE id='WIEN'")
        assertThat(get(path).path("trees").size()).isZero()
    }
}
