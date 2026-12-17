package com.drillcalc.app.ui.screens

import com.drillcalc.core.Families
import com.drillcalc.core.KillSheet
import com.drillcalc.core.WellData
import com.drillcalc.core.spec.Input
import com.drillcalc.core.spec.Link
import com.drillcalc.core.spec.Output
import com.drillcalc.core.spec.Pick
import com.drillcalc.core.spec.SheetSpec
import com.drillcalc.core.spec.SheetSpecs
import com.drillcalc.core.spec.Table

internal data class SearchHit(val module: ModuleSpec, val blurb: String, val opens: String)

private val aliases = mapOf(
    "directional-wells" to listOf("DD · Directional drilling"),
    "bits-lcm" to listOf("TFA · Total flow area"),
    "fit-calc" to listOf("Formation integrity test", "Leak-off test"),
    Modules.Control.id to listOf(
        "SCR pressure",
        "KMW · Kill mud weight", "SIDPP · Shut-in drill pipe pressure", "SICP · Shut-in casing pressure", "Pit gain",
    ),
    Modules.Kill.id to listOf("KMW · Kill mud weight", "SCR pressure"),
    Modules.Krp.id to listOf("SCR pressure"),
    Modules.Mud.id to listOf("ECD · Equivalent circulating density", "YP · Yield point", "PV · Plastic viscosity"),
    Modules.Circulation.id to listOf("Bottoms-up"),
    Modules.Well.id to listOf("BHP · Bottom hole pressure", "BF · Buoyancy factor", "Mud weight"),
)

private fun SheetSpec.fields() = buildSet<String> {
    hero?.let { add(it.label) }
    for (section in sections) {
        section.title?.let { add(it) }
        for (item in section.items) {
            when (item) {
                is Input -> add(item.label)
                is Output -> add(item.label)
                is Link -> add(item.label)
                is Pick -> {
                    add(item.label)
                    item.by.forEach { add(it.label) }
                }
                is Table -> item.columns.forEach { add(it.head) }
                else -> Unit
            }
        }
    }
}

private val punctuation = Regex("[^a-z0-9]+")
private fun String.normalized() = lowercase().replace(punctuation, " ").trim()

private class Target(val module: ModuleSpec) {
    val title = module.title.normalized()
    val description = "$title ${module.blurb.normalized()}"
    private val terms = if (KillSheet.byId(module.id) != null) aliases.getValue(Modules.Kill.id) else aliases[module.id].orEmpty()
    val fields = (terms + SheetSpecs.byId(module.id)?.fields().orEmpty())
        .associateWith { it.normalized() }
}

private val targets by lazy {
    (Modules.all + Modules.homeSheets.map { it.second }).associateWith { entry ->
        listOf(Target(entry)) + Families.byId(entry.id)?.variants.orEmpty().map { variant ->
            Target(requireNotNull(Modules.byId(variant.id)))
        }
    }
}

private enum class Rank { EXACT, TITLE, DESCRIPTION, FIELD }

internal fun searchHits(query: String, well: WellData, lastVariant: Map<String, String> = emptyMap()): List<SearchHit> {
    val phrase = query.normalized()
    if (phrase.isEmpty()) return emptyList()
    val parts = phrase.split(' ')
    val words = if (parts.all { it.length == 1 }) listOf(parts.joinToString("")) else parts
    fun String.matchesWord(word: String) = if (word.length <= 2) startsWith(word) || contains(" $word") else contains(word)

    return targets.mapNotNull { (entry, choices) ->
        val matches = choices.mapNotNull match@{ target ->
            val module = target.module
            val missing = words.filterNot { target.description.matchesWord(it) }
            val field = if (missing.isEmpty()) null else {
                target.fields.entries.firstOrNull { it.value == phrase }?.key
                    ?: target.fields.entries.firstOrNull { (_, label) -> missing.all { label.matchesWord(it) } }?.key
                    ?: return@match null
            }
            val rank = when {
                field != null -> Rank.FIELD
                target.title == phrase -> Rank.EXACT
                words.all { target.title.matchesWord(it) } -> Rank.TITLE
                else -> Rank.DESCRIPTION
            }
            val subtitle = when {
                module.id != entry.id -> listOfNotNull(module.title, field).joinToString(" · ")
                field != null -> field
                entry.id == KillSheet.ENTRY_ID -> killSheetReason(well)
                else -> entry.blurb
            }
            rank to SearchHit(entry, subtitle, module.id)
        }
        val best = matches.minByOrNull { it.first } ?: return@mapNotNull null
        val family = Families.byId(entry.id) ?: return@mapNotNull best
        val named = family.variants.firstOrNull { " $phrase ".contains(" ${it.label.normalized()} ") }
        val uniqueTitle = matches.singleOrNull { it.first <= Rank.TITLE }?.second?.opens
        val preferred = family.opening(well, lastVariant[entry.id])
        val destination = sequenceOf(named?.id, uniqueTitle, entry.id, preferred).firstNotNullOfOrNull { id ->
            matches.firstOrNull { it.second.opens == id }?.second
        }
        best.first to (destination ?: best.second)
    }.sortedBy { it.first }.map { it.second }
}
