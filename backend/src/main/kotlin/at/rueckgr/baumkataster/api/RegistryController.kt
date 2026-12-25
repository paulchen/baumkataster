package at.rueckgr.baumkataster.api

import io.swagger.v3.oas.annotations.OpenAPIDefinition
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.enums.ParameterIn
import io.swagger.v3.oas.annotations.info.Info
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.util.MultiValueMap
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@OpenAPIDefinition(info = Info(
    title = "Baumkataster", version = "v1",
    description = "Municipal tree registry. Send a previous ETag in If-None-Match to revalidate a response.",
))
@RestController
@RequestMapping("/api/v1", produces = ["application/json"])
@ApiResponse(responseCode = "304", description = "Unchanged since If-None-Match", content = [Content()])
class RegistryController(private val registry: RegistryRepository, private val responses: RegistryResponses) {
    @GetMapping("/trees")
    @Operation(summary = "List markers in a WGS84 viewport", responses = [
        ApiResponse(
            responseCode = "200", description = "Complete view ordered by tree ID",
            content = [Content(mediaType = "application/json", schema = Schema(implementation = TreeList::class))],
        ),
        ApiResponse(
            responseCode = "400", description = "Missing, repeated or invalid bbox",
            content = [Content(mediaType = "application/problem+json", schema = Schema(implementation = ProblemDetail::class))],
        ),
        ApiResponse(
            responseCode = "422", description = "Too many markers. Zoom in and retry.",
            content = [Content(mediaType = "application/problem+json", schema = Schema(implementation = ProblemDetail::class))],
        ),
    ])
    @Parameter(
        name = "bbox", `in` = ParameterIn.QUERY, required = true, schema = Schema(type = "string"),
        description = "west,south,east,north in degrees. Edges included. West < east and south < north.",
        example = "16.369,48.207,16.377,48.211",
    )
    fun trees(@Parameter(hidden = true) @RequestParam params: MultiValueMap<String, String>) =
        responses.markers(parseBox(params["bbox"]?.singleOrNull()))

    @GetMapping("/trees/{id}")
    @Operation(summary = "Look up a tree by its marker ID", responses = [
        ApiResponse(
            responseCode = "200", description = "Normalized tree details",
            content = [Content(mediaType = "application/json", schema = Schema(implementation = TreeDetails::class))],
        ),
        ApiResponse(
            responseCode = "400", description = "Invalid tree ID",
            content = [Content(mediaType = "application/problem+json", schema = Schema(implementation = ProblemDetail::class))],
        ),
        ApiResponse(
            responseCode = "404", description = "Unknown tree or disabled municipality",
            content = [Content(mediaType = "application/problem+json", schema = Schema(implementation = ProblemDetail::class))],
        ),
    ])
    fun tree(
        @Parameter(schema = Schema(type = "integer", format = "int64", minimum = "1")) @PathVariable id: String,
    ): ResponseEntity<ByteArray> {
        val treeId = id.toLongOrNull()?.takeIf { it > 0 }
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Tree ID must be a positive integer.")
        val tree = registry.tree(treeId) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Tree not found.")
        return responses.json(tree)
    }

    @GetMapping("/municipalities")
    @Operation(summary = "List enabled municipalities", responses = [
        ApiResponse(
            responseCode = "200", description = "Municipalities ordered by ID",
            content = [Content(mediaType = "application/json", schema = Schema(implementation = MunicipalityList::class))],
        ),
    ])
    fun municipalities() = responses.json(MunicipalityList(registry.municipalities()))

    @GetMapping("/municipalities/{id}")
    @Operation(summary = "Get coverage, data freshness and attribution", responses = [
        ApiResponse(
            responseCode = "200", description = "Municipality metadata",
            content = [Content(mediaType = "application/json", schema = Schema(implementation = Municipality::class))],
        ),
        ApiResponse(
            responseCode = "404", description = "Unknown or disabled municipality",
            content = [Content(mediaType = "application/problem+json", schema = Schema(implementation = ProblemDetail::class))],
        ),
    ])
    fun municipality(@Parameter(example = "WIEN") @PathVariable id: String): ResponseEntity<ByteArray> {
        val city = registry.municipality(id.uppercase())
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Municipality not found.")
        return responses.json(city)
    }

    private fun parseBox(value: String?): BoundingBox {
        fun invalid(): Nothing = throw ResponseStatusException(
            HttpStatus.BAD_REQUEST,
            "Supply one bbox as west,south,east,north in degrees with west < east and south < north.",
        )

        val parts = value?.split(',', limit = 5) ?: invalid()
        if (parts.size != 4) invalid()
        val (west, south, east, north) = parts.map {
            val number = it.trim()
            if (!DECIMAL.matches(number)) invalid()
            number.toDoubleOrNull() ?: invalid()
        }
        if (west !in -180.0..180.0 || east !in -180.0..180.0 || west >= east ||
            south !in -90.0..90.0 || north !in -90.0..90.0 || south >= north
        ) invalid()
        return BoundingBox(west, south, east, north)
    }

    private companion object {
        val DECIMAL = Regex("""[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?""")
    }
}
