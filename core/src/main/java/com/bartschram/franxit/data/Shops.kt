package com.bartschram.franxit.data

/**
 * How a shop is named in the app: as its website ("Bol.com", "Coolblue.be") instead of the
 * label vergelijk.be uses ("Bol."). Only for showing; matching (discounts, shop links) uses
 * the original name.
 */
object Shops {

    /** vergelijk.be's labels for shops whose website isn't in their name. */
    private val SITES = mapOf(
        "bol" to "Bol.com",
        "bol." to "Bol.com",
        "amazon" to "Amazon.com.be",
        // There is no amazon.be: Belgium's Amazon is amazon.com.be, whatever a source calls it.
        "amazon.be" to "Amazon.com.be",
        "mediamarkt" to "MediaMarkt.be",
        "fnac" to "Fnac.be",
        "cameranu" to "Cameranu.be",
        "vanden borre" to "VandenBorre.be",
        "krefel" to "Krefel.be",
        "coolblue" to "Coolblue.be",
        "dreamland" to "Dreamland.be",
        "x2o" to "X2O.be",
        "bax music" to "Bax-shop.be",
        // Google Shopping's name for Conrad, whose link goes to conrad.nl (business prices, without VAT): the same
        // shop as Conrad.be, read at its Belgian site.
        "conrad" to "Conrad.be",
        "conrad electronic" to "Conrad.be",
        "bax-shop" to "Bax-shop.be",
        "gear4music" to "Gear4music.be",
    )

    /**
     * Shops vergelijk.be lists by their Belgian site ("Coolblue.be", "Dyson.be"), by that name without ".be": a shop
     * that has a Belgian site of its own. Its Dutch site ("Coolblue.nl", from vergelijk.nl or Google) is the same shop,
     * shown and read as its Belgian one, at the Belgian price.
     */
    private val BELGIAN_SITES: Map<String, String> = VergelijkShops.NAMES
        .filter { it.lowercase().endsWith(".be") && !it.lowercase().endsWith(".com.be") }
        .associateBy { it.lowercase().removeSuffix(".be") }

    /** The Belgian site of a shop named by its Dutch one ("coolblue.nl" → "coolblue.be"); null for any other. */
    fun belgianSiteOf(raw: String): String? {
        val s = raw.trim().lowercase().removePrefix("www.")
        if (!s.endsWith(".nl")) return null
        return BELGIAN_SITES[s.removeSuffix(".nl")]?.lowercase()
    }

    private val DOMAIN = Regex("""^[\w-]+(\.[\w-]+)*\.(be|com|nl|eu|de|fr|net|shop)$""", RegexOption.IGNORE_CASE)

    /** Sellers on a shop's marketplace, shown under the shop's own site. */
    private val PARTNERS = mapOf(
        "bol plaza" to "Bol.com",
        "amazon marketplace" to "Amazon.com.be",
        "fnac marketplace" to "Fnac.be",
    )

    /**
     * [partners]: say "partner" for marketplace sellers ("Bol.com partner"), where it matters which
     * one it is, as when picking the shop a discount is for. Elsewhere they're just "Bol.com".
     */
    fun name(raw: String, partners: Boolean = false): String {
        val trimmed = raw.trim().removePrefix("www.")
        // Without accents: Google Shopping writes "Krëfel".
        val key = java.text.Normalizer.normalize(trimmed.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        SITES[key]?.let { return it }
        PARTNERS[key]?.let { return if (partners) "$it partner" else it }
        // A shop's Dutch site when it has a Belgian one: shown as the Belgian one ("Coolblue.nl" is Coolblue.be).
        if (key.endsWith(".nl")) BELGIAN_SITES[key.removeSuffix(".nl")]?.let { return it }
        // Already a website ("coolblue.be", "Techinn.com"): just a capital first letter.
        if (DOMAIN.matches(trimmed)) return trimmed.replaceFirstChar { it.uppercase() }
        // A name in small letters only ("nintendo", as Google Shopping writes some shops): with a capital.
        if (trimmed.isNotEmpty() && trimmed.none { it.isUpperCase() }) return trimmed.replaceFirstChar { it.uppercase() }
        return trimmed
    }

    /**
     * Telecom operators (Telenet, Proximus, BASE, Orange, …): the prices of their phones and TVs go with a subscription
     * (Telenet's iPhone 17 at € 779 "with internet or an extra mobile subscription"), so they're no shop to compare.
     * By the words of a shop's name or site ("Telenet", "www2.telenet.be", "Mobile Vikings").
     */
    fun isTelecomOperator(shop: String): Boolean {
        val words = shop.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        return words.any { it in TELECOM } || words.zipWithNext().any { (a, b) -> a + b in TELECOM } ||
            // Their own shops by another name ("telenetshop.auva.be", "proximusshop"): the longer names inside a word too.
            words.any { w -> TELECOM_IN_WORDS.any { it in w } }
    }

    /** Operators' names long and particular enough to count inside a word. */
    private val TELECOM_IN_WORDS = setOf("proximus", "telenet", "mobilevikings", "lycamobile", "vodafone", "scarlet")

    private val TELECOM = setOf(
        // Belgium
        "proximus", "telenet", "base", "orange", "scarlet", "voo", "mobilevikings", "yoin", "digi", "lycamobile", "lebara",
        // The Netherlands
        "kpn", "vodafone", "odido", "tmobile", "simyo",
        // A shop's own telecom shop, with subscriptions (telecom.mediamarkt.be: a Galaxy S25 at € 9), and "Hey Telecom".
        "telecom",
    )
}
