package com.bartschram.franxit.data

import java.net.URI
import java.net.URLEncoder

/**
 * Franxit's affiliate codes, added to a shop's link when you open it: the shop then knows a sale came through
 * Franxit. Only on the shop's own pages, never changing which page opens or its price.
 */
object Affiliate {

    /** bol.com's partner programme: its codes, as bol.com gives them. */
    private val BOL = linkedMapOf(
        "Referrer" to "ADVNLPPceeb9100f7aa21070065bba51d681563957",
        "utm_source" to "1563957",
        "utm_medium" to "Affiliates",
        "utm_campaign" to "CPS",
        "utm_content" to "txl",
    )

    /** Whether a shop's links carry Franxit's codes (said under the shops, see the app's Shops today). */
    fun isPartner(seller: String): Boolean = Shops.name(seller).equals("Bol.com", ignoreCase = true)

    /** [url] with Franxit's codes when it's a page of a shop with a partner programme; as it is otherwise. */
    fun tag(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return url
        if (uri.scheme?.lowercase() != "https" || (host != "bol.com" && !host.endsWith(".bol.com"))) return url
        // Its own parameters kept (a variant, a seller); someone else's codes replaced by Franxit's.
        val kept = uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() && it.substringBefore('=') !in BOL.keys }
        val ours = BOL.map { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }
        val query = (kept + ours).joinToString("&")
        val base = url.substringBefore('#').substringBefore('?')
        val fragment = uri.rawFragment?.let { "#$it" }.orEmpty()
        return "$base?$query$fragment"
    }
}
