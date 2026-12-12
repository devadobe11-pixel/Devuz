package seyir.app.ui

import com.lagradost.cloudstream3.SearchQuality
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import seyir.core.hls.QualityTarget

fun orderedLinks(links: List<ExtractorLink>, target: QualityTarget = QualityTarget.Highest): List<ExtractorLink> =
    seyir.shared.orderedLinks(links, target)
fun qualityOf(link: ExtractorLink): Int = seyir.shared.qualityOf(link)
internal fun isCamPrintText(text: String, ignoreTitle: String? = null): Boolean = seyir.shared.isCamPrintText(text, ignoreTitle)
internal fun isCamQuality(quality: SearchQuality?): Boolean = seyir.shared.isCamQuality(quality)
internal fun isCamSearchResponse(item: SearchResponse, targetTitle: String? = null): Boolean = seyir.shared.isCamSearchResponse(item, targetTitle)
internal fun isCamLink(link: ExtractorLink): Boolean = seyir.shared.isCamLink(link)
internal fun searchQualityRank(item: SearchResponse, targetTitle: String? = null): Int = seyir.shared.searchQualityRank(item, targetTitle)
internal fun searchQualityBadge(item: SearchResponse, targetTitle: String? = null): String? = seyir.shared.searchQualityBadge(item, targetTitle)
