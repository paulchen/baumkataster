package at.rueckgr.baumkataster.api

import com.github.benmanes.caffeine.cache.Caffeine
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import tools.jackson.databind.ObjectMapper
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.HexFormat

@Component
class RegistryResponses(
    private val registry: RegistryRepository,
    private val mapper: ObjectMapper,
    @Value("\${api.max.markers:5000}") val maxMarkers: Int,
) {
    init {
        require(maxMarkers in 1..10_000) { "API_MAX_MARKERS must be between 1 and 10000" }
    }

    private data class View(val box: BoundingBox, val sources: List<Pair<String, Instant?>>)

    // A null response remembers an oversized view without retaining any of its markers.
    private class ViewResult(val response: ResponseEntity<ByteArray>?)

    // Account for keys and headers too, so empty views cannot grow the cache without bound.
    private val views = Caffeine.newBuilder()
        .maximumWeight(16L * 1024 * 1024)
        .weigher<View, ViewResult> { _, result -> 1024 + (result.response?.body?.size ?: 0) }
        .expireAfterWrite(Duration.ofMinutes(1))
        .build<View, ViewResult>()

    fun markers(box: BoundingBox): ResponseEntity<ByteArray> {
        val sources = registry.snapshot()
        // Until the first import commits there is no snapshot to cache.
        val result = if (sources.none { it.second != null }) {
            load(box)
        } else {
            views.get(View(box, sources)) { load(box) }
        }
        return result.response ?: throw ResponseStatusException(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "The bounding box contains more than $maxMarkers trees. Zoom in and try again.",
        )
    }

    private fun load(box: BoundingBox): ViewResult {
        val markers = registry.markers(box, maxMarkers + 1)
        return ViewResult(if (markers.size > maxMarkers) null else json(TreeList(markers)))
    }

    fun json(value: Any): ResponseEntity<ByteArray> {
        val bytes = mapper.writeValueAsBytes(value)
        val digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
        // Compressed and uncompressed responses share a weak validator.
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_JSON)
            .cacheControl(CacheControl.noCache())
            .varyBy(HttpHeaders.ACCEPT_ENCODING)
            .eTag("W/\"$digest\"")
            .body(bytes)
    }
}
