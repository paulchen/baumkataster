package at.rueckgr.android.baumkatasterwien

import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import okio.GzipSink
import okio.buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RegistryRepositoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val client by lazy { registryClient(folder.newFolder()) }
    private val repository by lazy { HttpRegistryRepository(server.url("/api/v1/").toString(), client) }
    private val vienna = Viewport(16.369, 48.207, 16.377, 48.211)
    private val city = """{"id":"WIEN","name":"Wien","measurementsEstimated":false}"""
    private val list = """{"municipalities":[$city]}"""

    @After fun close() {
        client.cache?.close()
        client.connectionPool.evictAll()
        server.shutdown()
    }

    @Test fun listAndMetadataPreserveSinglePointDatesAndNulls() = runBlocking {
        server.enqueue(MockResponse().setBody(list))
        val pending = repository.municipalities().single()
        assertEquals("/api/v1/municipalities", server.takeRequest().path)
        assertNull(pending.extent)
        assertNull(pending.lastSuccessfulImportAt)
        server.enqueue(MockResponse().setBody("""
            {"id":"WIEN","name":"Wien","measurementsEstimated":false,
             "sourceDate":"2026-01-02","lastSuccessfulImportAt":"2026-02-01T22:15:00Z",
             "extent":{"west":16.3,"south":48.2,"east":16.3,"north":48.2},"future":42}
        """))
        val metadata = repository.municipality(pending.id)
        assertEquals("/api/v1/municipalities/WIEN", server.takeRequest().path)
        assertEquals(LocalDate.of(2026, 1, 2), metadata.sourceDate)
        assertEquals(Instant.parse("2026-02-01T22:15:00Z"), metadata.lastSuccessfulImportAt)
        assertEquals(Extent(16.3, 48.2, 16.3, 48.2), metadata.extent)
    }

    @Test fun gzippedMarkersAndPartialDetailsKeepPrecision() = runBlocking {
        val fields = """"id":4294967297,"municipalityId":"WIEN","longitude":16.37,"latitude":48.21"""
        val zipped = Buffer()
        GzipSink(zipped).buffer().use {
            it.writeUtf8("""{"trees":[{$fields,"commonName":"Berg-Ahorn","heightMinM":5.75,"heightMaxM":null}]}""")
        }
        server.enqueue(MockResponse().setHeader("Content-Encoding", "gzip").setBody(zipped))
        val original = Locale.getDefault()
        val marker = try {
            Locale.setDefault(Locale.GERMANY)
            repository.markers(vienna).single()
        } finally {
            Locale.setDefault(original)
        }
        val url = server.takeRequest().requestUrl!!
        assertEquals("/api/v1/trees", url.encodedPath)
        assertEquals(listOf("16.369,48.207,16.377,48.211"), url.queryParameterValues("bbox"))
        assertEquals("5.75".toBigDecimal(), marker.heightMinM)
        assertNull(marker.heightMaxM)
        assertEquals("Berg-Ahorn", marker.commonName)
        server.enqueue(MockResponse().setBody("""
            {$fields,"measurementsEstimated":true,"treeNumber":"007","updatedAt":"2026-01-01T00:00:00Z",
             "trunkCircumferenceCm":125.500000000000001,"plantingYearText":"ca. 1910"}
        """))
        val tree = repository.tree(marker.id)
        assertEquals("/api/v1/trees/4294967297", server.takeRequest().path)
        assertEquals(marker.id, tree.id)
        assertEquals("007", tree.treeNumber)
        assertNull(tree.scientificName)
        assertNull(tree.plantingYear)
        assertEquals("ca. 1910", tree.plantingYearText)
        assertEquals("125.500000000000001".toBigDecimal(), tree.trunkCircumferenceCm)
        assertTrue(tree.measurementsEstimated)
    }

    @Test fun rejectsDegenerateAndOutOfRangeRequests() {
        assertThrows(IllegalArgumentException::class.java) { Viewport(1.0, 0.0, 1.0, 2.0) }
        assertThrows(IllegalArgumentException::class.java) { Viewport(-181.0, 1.0, 2.0, 3.0) }
        assertThrows(IllegalArgumentException::class.java) { Viewport(1.0, 2.0, 3.0, 91.0) }
    }

    @Test fun revalidatesWeakTagAndReplacesCachedBody() = runBlocking {
        fun response(tag: String) = MockResponse()
            .setHeader("Cache-Control", "no-cache")
            .setHeader("ETag", tag)
        val old = "W/\"first\""
        val new = "W/\"second\""
        server.enqueue(response(old).setBody(list))
        server.enqueue(response(old).setResponseCode(304))
        server.enqueue(response(new).setBody("""{"municipalities":[]}"""))
        server.enqueue(response(new).setResponseCode(304))
        for (tag in listOf(null, old, old, new)) {
            val result = repository.municipalities()
            assertEquals(tag, server.takeRequest().getHeader("If-None-Match"))
            assertEquals(if (server.requestCount <= 2) 1 else 0, result.size)
        }
    }

    @Test fun distinguishesProblemDetailsErrorsAndInvalidData() = runBlocking {
        for ((status, type) in mapOf(400 to Failure.BAD_REQUEST, 404 to Failure.MISSING,
            422 to Failure.TOO_MANY, 503 to Failure.SERVER, 200 to Failure.INVALID_DATA)) {
            val body = if (status == 404) """{"status":404,"detail":"Gone"}""" else "invalid"
            server.enqueue(MockResponse().setResponseCode(status).setBody(body))
            try {
                repository.markers(vienna)
                fail("Expected failure for $status")
            } catch (e: RegistryException) {
                assertEquals(type, e.failure)
                assertEquals(if (status == 404) "Gone" else null, e.problem?.detail)
            }
        }
        server.enqueue(MockResponse().setBody("""{"trees":[]}"""))
        assertTrue(repository.markers(vienna).isEmpty())
    }

    @Test fun rejectsMalformedMeasurementsAndMissingRequiredFields() = runBlocking {
        val fields = """"id":1,"municipalityId":"WIEN","latitude":48,"longitude":16"""
        for (invalid in listOf("""{$fields,"heightMinM":{}}""", """{"id":1}""")) {
            server.enqueue(MockResponse().setBody("""{"trees":[$invalid]}"""))
            try {
                repository.markers(vienna)
                fail("Expected malformed data to fail")
            } catch (e: RegistryException) {
                assertEquals(Failure.INVALID_DATA, e.failure)
            }
        }
    }

    @Test fun cancellationReachesHttpCall() = runBlocking {
        val cancelled = CompletableDeferred<Unit>()
        val observer = object : EventListener() {
            override fun canceled(call: Call) { cancelled.complete(Unit) }
        }
        val repo = HttpRegistryRepository(server.url("/").toString(), client.newBuilder().eventListener(observer).build())
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val job = launch(start = CoroutineStart.UNDISPATCHED) { repo.municipalities() }
        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        job.cancelAndJoin()
        withTimeout(5000) { cancelled.await() }
    }

    @Test fun timeoutIsRecoverable() = runBlocking {
        val short = client.newBuilder().callTimeout(300, TimeUnit.MILLISECONDS).build()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        try {
            HttpRegistryRepository(server.url("/").toString(), short).municipalities()
            fail("Expected timeout")
        } catch (e: RegistryException) {
            assertEquals(Failure.NETWORK, e.failure)
        }
    }
}
