@file:UseSerializers(DecimalSerializer::class, DateSerializer::class, InstantSerializer::class)

package at.rueckgr.android.baumkatasterwien

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class MunicipalityList(val municipalities: List<Municipality>)

@Serializable
data class Municipality(
    val id: String,
    val name: String,
    val extent: Extent? = null,
    val sourceDate: LocalDate? = null,
    val lastSuccessfulImportAt: Instant? = null,
    val measurementsEstimated: Boolean,
    val attribution: String? = null,
    val license: String? = null,
)

@Serializable
data class Extent(val west: Double, val south: Double, val east: Double, val north: Double)

data class Viewport(val west: Double, val south: Double, val east: Double, val north: Double) {
    init {
        require(west >= -180 && east <= 180 && west < east)
        require(south >= -90 && north <= 90 && south < north)
    }

    fun query() = "$west,$south,$east,$north"
}

@Serializable
data class TreeList(val trees: List<TreeMarker>)

@Serializable
data class TreeMarker(
    val id: Long,
    val municipalityId: String,
    val longitude: Double,
    val latitude: Double,
    val heightMinM: BigDecimal? = null,
    val heightMaxM: BigDecimal? = null,
    val commonName: String? = null,
)

@Serializable
data class TreeDetails(
    val id: Long,
    val municipalityId: String,
    val longitude: Double,
    val latitude: Double,
    val scientificName: String? = null,
    val commonName: String? = null,
    val treeNumber: String? = null,
    val plantingYear: Int? = null,
    val plantingYearText: String? = null,
    val heightMinM: BigDecimal? = null,
    val heightMaxM: BigDecimal? = null,
    val crownDiameterMinM: BigDecimal? = null,
    val crownDiameterMaxM: BigDecimal? = null,
    val trunkCircumferenceCm: BigDecimal? = null,
    val measurementsEstimated: Boolean,
    val updatedAt: Instant,
)

@Serializable
data class Problem(val status: Int? = null, val title: String? = null, val detail: String? = null)

private object DecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor = PrimitiveSerialDescriptor("Decimal", PrimitiveKind.DOUBLE)
    override fun deserialize(decoder: Decoder): BigDecimal {
        val token = (decoder as JsonDecoder).decodeJsonElement() as? JsonPrimitive
        return token?.takeUnless { it.isString }?.content?.toBigDecimalOrNull()
            ?: throw SerializationException("Expected a decimal measurement")
    }

    override fun serialize(encoder: Encoder, value: BigDecimal) =
        (encoder as JsonEncoder).encodeJsonElement(JsonPrimitive(value))
}

private object DateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("Date", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
}

private object InstantSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
}
