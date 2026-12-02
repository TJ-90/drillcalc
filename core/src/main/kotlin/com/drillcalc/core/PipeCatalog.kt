package com.drillcalc.core

/**
 * The tubular catalogue from the workbook's (hidden) STRING DATA sheet:
 * casing, drill pipe, HWDP and drill collars with OD, weight, ID and capacity.
 */
data class CatalogEntry(
    val type: String,
    val od: Double,
    val ppf: Double?,
    val id: Double,
    /** bbl/ft as listed in the workbook (falls back to ID²/1029.4 when blank). */
    val capacity: Double,
    val grade: String,
) {
    val tubularType: TubularType
        get() = when (type) {
            "DP" -> TubularType.DP
            "HWDP" -> TubularType.HWDP
            "DC" -> TubularType.DC
            else -> TubularType.OTHER
        }
}

/** Casing sizes grouped by OD + weight (grades share the same ID). */
data class CasingSize(val od: Double, val ppf: Double, val id: Double, val grades: List<String>)

object PipeCatalog {

    val entries: List<CatalogEntry> by lazy { load() }

    val drillString: List<CatalogEntry> by lazy { entries.filter { it.type != "CASING" } }

    val casing: List<CasingSize> by lazy {
        entries.filter { it.type == "CASING" && it.ppf != null }
            .groupBy { Triple(it.od, it.ppf!!, it.id) }
            .map { (k, v) -> CasingSize(k.first, k.second, k.third, v.map { it.grade }.filter { it.isNotBlank() }.distinct()) }
            .sortedWith(compareBy({ it.od }, { it.ppf }))
    }

    val casingOds: List<Double> by lazy { casing.map { it.od }.distinct().sorted() }

    private fun load(): List<CatalogEntry> {
        val stream = PipeCatalog::class.java.getResourceAsStream("/com/drillcalc/core/string_data.csv")
            ?: return emptyList()
        return stream.bufferedReader().useLines { lines ->
            lines.drop(1).mapNotNull { line ->
                val c = line.split(',')
                if (c.size < 6) return@mapNotNull null
                val od = c[1].toDoubleOrNull() ?: return@mapNotNull null
                val id = c[3].toDoubleOrNull() ?: return@mapNotNull null
                CatalogEntry(
                    type = c[0].trim(),
                    od = od,
                    ppf = c[2].toDoubleOrNull(),
                    id = id,
                    capacity = c[4].toDoubleOrNull() ?: (id * id / K.CAP),
                    grade = c[5].trim(),
                )
            }.toList()
        }
    }
}
