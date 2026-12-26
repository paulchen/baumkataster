package at.rueckgr.android.baumkatasterwien

import java.io.File
import java.io.IOException
import java.time.DateTimeException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface RegistryRepository {
    suspend fun municipalities(): List<Municipality>
    suspend fun municipality(id: String): Municipality
    suspend fun markers(viewport: Viewport): List<TreeMarker>
    suspend fun tree(id: Long): TreeDetails
}

internal interface RegistryApi {
    @GET("municipalities")
    suspend fun municipalities(): Response<MunicipalityList>

    @GET("municipalities/{id}")
    suspend fun municipality(@Path("id") id: String): Response<Municipality>

    @GET("trees")
    suspend fun markers(@Query("bbox") bbox: String): Response<TreeList>

    @GET("trees/{id}")
    suspend fun tree(@Path("id") id: Long): Response<TreeDetails>
}

enum class Failure { NETWORK, INVALID_DATA, BAD_REQUEST, MISSING, TOO_MANY, SERVER }

class RegistryException(
    val failure: Failure,
    val problem: Problem? = null,
    cause: Throwable? = null,
) : Exception(failure.name, cause)

internal fun registryClient(cacheDirectory: File) = OkHttpClient.Builder()
    .cache(Cache(cacheDirectory, 10L * 1024 * 1024))
    .followRedirects(false)
    .connectTimeout(5, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .callTimeout(20, TimeUnit.SECONDS)
    .build()

class HttpRegistryRepository(baseUrl: String, client: OkHttpClient) : RegistryRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val api = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(RegistryApi::class.java)

    override suspend fun municipalities() = request { api.municipalities() }.municipalities
    override suspend fun municipality(id: String) = request { api.municipality(id) }
    override suspend fun markers(viewport: Viewport) = request { api.markers(viewport.query()) }.trees
    override suspend fun tree(id: Long) = request { api.tree(id) }

    private suspend fun <T> request(call: suspend () -> Response<T>): T {
        val response = try {
            call()
        } catch (e: IOException) {
            throw RegistryException(Failure.NETWORK, cause = e)
        } catch (e: SerializationException) {
            throw RegistryException(Failure.INVALID_DATA, cause = e)
        } catch (e: DateTimeException) {
            throw RegistryException(Failure.INVALID_DATA, cause = e)
        }
        if (response.isSuccessful) {
            return response.body() ?: throw RegistryException(Failure.INVALID_DATA)
        }
        val failure = when (response.code()) {
            400 -> Failure.BAD_REQUEST
            404 -> Failure.MISSING
            422 -> Failure.TOO_MANY
            else -> Failure.SERVER
        }
        val problem = response.errorBody()?.use {
            try {
                json.decodeFromString<Problem>(it.string())
            } catch (_: SerializationException) {
                null // A proxy can return HTML instead of problem+json.
            }
        }
        throw RegistryException(failure, problem)
    }
}
