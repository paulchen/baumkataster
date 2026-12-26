package at.rueckgr.baumkataster.api

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

data class BoundingBox(val west: Double, val south: Double, val east: Double, val north: Double)

data class TreeList(val trees: List<TreeMarker>)

data class TreeMarker(
    val id: Long,
    val municipalityId: String,
    val longitude: Double,
    val latitude: Double,
    val heightMinM: BigDecimal?,
    val heightMaxM: BigDecimal?,
    val commonName: String?,
)

data class TreeDetails(
    val id: Long,
    val municipalityId: String,
    val longitude: Double,
    val latitude: Double,
    val scientificName: String?,
    val commonName: String?,
    val treeNumber: String?,
    val plantingYear: Int?,
    val plantingYearText: String?,
    val heightMinM: BigDecimal?,
    val heightMaxM: BigDecimal?,
    val crownDiameterMinM: BigDecimal?,
    val crownDiameterMaxM: BigDecimal?,
    val trunkCircumferenceCm: BigDecimal?,
    val measurementsEstimated: Boolean,
    val updatedAt: Instant,
)

data class MunicipalityList(val municipalities: List<Municipality>)

data class Municipality(
    val id: String,
    val name: String,
    val extent: BoundingBox?,
    val sourceDate: LocalDate?,
    val lastSuccessfulImportAt: Instant?,
    val measurementsEstimated: Boolean,
    val attribution: String?,
    val license: String?,
)
