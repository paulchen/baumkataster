package at.rueckgr.baumkataster.api

import org.springframework.http.HttpStatus
import org.springframework.util.MultiValueMap
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/api/v1")
class RegistryController(private val registry: RegistryRepository) {
    @GetMapping("/trees")
    fun trees(@RequestParam params: MultiValueMap<String, String>): TreeList {
        val box = parseBox(params["bbox"]?.singleOrNull())
        // Fetch one extra marker so clients never mistake a partial view for a complete one.
        val markers = registry.markers(box, MAX_MARKERS + 1)
        if (markers.size > MAX_MARKERS) {
            throw ResponseStatusException(
                HttpStatus.UNPROCESSABLE_CONTENT,
                "The bounding box contains more than $MAX_MARKERS trees. Zoom in and try again.",
            )
        }
        return TreeList(markers)
    }

    @GetMapping("/trees/{id}")
    fun tree(@PathVariable id: String): TreeDetails {
        val treeId = id.toLongOrNull()?.takeIf { it > 0 }
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Tree ID must be a positive integer.")
        return registry.tree(treeId) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Tree not found.")
    }

    @GetMapping("/municipalities")
    fun municipalities() = MunicipalityList(registry.municipalities())

    @GetMapping("/municipalities/{id}")
    fun municipality(@PathVariable id: String): Municipality =
        registry.municipality(id.uppercase())
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Municipality not found.")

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
        const val MAX_MARKERS = 5000
        val DECIMAL = Regex("""[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?""")
    }
}
