package at.rueckgr.baumkataster.importer

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.GZIPInputStream

@Component
class DataDownloader {
    private val log = LoggerFactory.getLogger(javaClass)
    private val maxAttempts = 9

    // Finish each download before parsing so retrying cannot emit a partial page twice.
    fun <T> download(uri: URI, parse: (Path) -> T): T {
        val file = Files.createTempFile("baumkataster-", ".part")
        try {
            for (attempt in 1..maxAttempts) {
                try {
                    fetch(uri, file)
                    break
                } catch (e: IOException) {
                    if (attempt == maxAttempts) throw e
                    val backoff = minOf(16L, 1L shl (attempt - 1))
                    val delay = maxOf(backoff, (e as? RetryableStatus)?.retryAfter ?: 0L)
                    check(delay <= 300) { "Provider requires a longer delay. Try again later." }
                    log.warn("Download from {} failed ({}), retrying in {}s", uri.host, e.message, delay)
                    Thread.sleep(delay * 1000)
                }
            }
            return parse(file)
        } finally {
            Files.deleteIfExists(file)
        }
    }

    private class RetryableStatus(code: Int, val retryAfter: Long?) : IOException("HTTP $code")

    private fun fetch(uri: URI, file: Path) {
        val connection = uri.toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 90_000
            connection.setRequestProperty("Connection", "close")
            connection.setRequestProperty("User-Agent", "Baumkataster/1.0 (+https://github.com/paulchen/baumkataster)")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            val status = connection.responseCode
            if (status in 500..599 || status == 429 || status == 408) {
                val retryAfter = connection.getHeaderField("Retry-After")?.let { value ->
                    value.toLongOrNull() ?: (connection.getHeaderFieldDate("Retry-After", 0) -
                        System.currentTimeMillis() + 999) / 1000
                }
                throw RetryableStatus(status, retryAfter)
            }
            check(status == 200) { "Unexpected HTTP $status from ${uri.host}" }
            val stream = connection.inputStream
            val gzip = connection.contentEncoding.equals("gzip", ignoreCase = true)
            val bytes = stream.use {
                (if (gzip) GZIPInputStream(it) else it).use { input ->
                    Files.newOutputStream(file).use { output -> input.copyTo(output) }
                }
            }
            if (!gzip && connection.contentLengthLong >= 0 && bytes != connection.contentLengthLong) {
                throw IOException("Incomplete response")
            }
        } finally {
            connection.disconnect()
        }
    }
}
