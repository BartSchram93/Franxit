package com.bartschram.franxit.data

import android.content.Context
import androidx.core.content.edit
import com.bartschram.franxit.scrape.GoogleShopping
import org.json.JSONArray
import org.json.JSONObject

/**
 * Your SerpApi key for Google Shopping, how many searches the app used this month, and each
 * product's shop pages from its last search. Kept on the phone only.
 */
object ShoppingSettings {

    private const val PREFS = "google_shopping"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Google Shopping goes through Franxit's own search service; always on. */
    @Suppress("UNUSED_PARAMETER")
    fun enabled(context: Context? = null): Boolean = GoogleShopping.PROXY.isNotBlank()

    /** The wording of the search that worked last time for this product: tried first next time. */
    fun extraTerm(context: Context, productId: Long): String? = prefs(context).getString("extra_term_$productId", null)

    fun setExtraTerm(context: Context, productId: Long, term: String) =
        prefs(context).edit { putString("extra_term_$productId", term) }

    /** Bumped when the way results are found or filtered changes, so older saved results aren't reused. */
    private const val EXTRA_VERSION = 7

    /** Google Shopping offers for a product, saved so a later refresh doesn't search again: used for [days] days (more for "nothing found": no searches wasted). */
    fun saveExtraOffers(context: Context, productId: Long, day: String, offers: List<ShopOffer>, days: Int = 1) =
        saveOffers(context, "extra_offers_$productId", EXTRA_VERSION, day, offers, days)

    fun extraOffers(context: Context, productId: Long, day: String): List<ShopOffer>? =
        loadOffers(context, "extra_offers_$productId", EXTRA_VERSION, day)

    /** Google Shopping's offers from the last search, however long ago: shown while a fresh search runs, so prices don't jump. */
    fun lastExtraOffers(context: Context, productId: Long): List<ShopOffer>? =
        loadOffers(context, "extra_offers_$productId", EXTRA_VERSION, null)

    /** The day a Google Shopping product (one tracked by its search) was last searched for; null when never. */
    fun googleDay(context: Context, productId: Long): String? = prefs(context).getString("google_day_$productId", null)

    fun saveGoogleDay(context: Context, productId: Long, day: String) {
        prefs(context).edit().putString("google_day_$productId", day).apply()
    }

    /** The day of Google Shopping's last search for a product ("2026-11-24"), whatever it found; null when never. */
    fun lastExtraDay(context: Context, productId: Long): String? =
        prefs(context).getString("extra_offers_$productId", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?.takeIf { it.optInt("v") == EXTRA_VERSION }?.optString("day")?.takeIf { it.isNotBlank() }

    /** Bumped when the way Shoparize's results are found or filtered changes. */
    private const val SHOPARIZE_VERSION = 5

    /** Shoparize's offers for a product, kept like Google Shopping's: asked once a day, "nothing found" for [days] days. */
    fun saveShoparizeOffers(context: Context, productId: Long, day: String, offers: List<ShopOffer>, days: Int = 1) =
        saveOffers(context, "shoparize_offers_$productId", SHOPARIZE_VERSION, day, offers, days)

    fun shoparizeOffers(context: Context, productId: Long, day: String): List<ShopOffer>? =
        loadOffers(context, "shoparize_offers_$productId", SHOPARIZE_VERSION, day)

    private fun saveOffers(context: Context, key: String, version: Int, day: String, offers: List<ShopOffer>, days: Int) {
        val json = JSONObject().put("v", version).put("day", day)
            .put("until", OfferCache.until(day, days)).put(
            "offers",
            org.json.JSONArray(offers.map { JSONObject().put("seller", it.seller).put("price", it.price).also { o -> it.inStock?.let { s -> o.put("inStock", s) } } }),
        )
        prefs(context).edit { putString(key, json.toString()) }
    }

    /** The shops' own product pages Shoparize's links named, by shop: for the Buy button. Replaces the earlier ones. */
    fun saveShoparizeLinks(context: Context, productId: Long, links: Map<String, String>) {
        val json = JSONObject()
        links.forEach { (shop, link) -> json.put(TrustedShops.key(shop), link) }
        prefs(context).edit { putString("shoparize_links_$productId", json.toString()) }
    }

    /** The brand the product's own page names ("999 Games"), from its last check: to search other shops with. */
    fun saveBrand(context: Context, productId: Long, brand: String) = prefs(context).edit { putString("brand_$productId", brand) }

    fun brand(context: Context, productId: Long): String? = prefs(context).getString("brand_$productId", null)?.takeIf { it.isNotBlank() }

    /**
     * A shop's product page the app found itself (on DuckDuckGo) and read as this product: kept apart from the
     * links the sources give, so the Buy button only takes it when there's no better one (vergelijk.be's own link
     * for 123inkt.be went to the product, a found one once to a list of ink for that printer).
     */
    fun saveFoundLink(context: Context, productId: Long, shop: String, link: String) {
        val all = prefs(context).getString("found_links_$productId", null)?.let(::JSONObject) ?: JSONObject()
        prefs(context).edit { putString("found_links_$productId", all.put(TrustedShops.key(shop), link).toString()) }
    }

    /**
     * Once per product: the links of shops Google Shopping didn't give ([fromGoogle]) are dropped. The version before
     * kept the pages it found itself among them, and one was a list of ink instead of 123inkt.be's printer; they are
     * kept apart since, and only once read as the product.
     */
    fun cleanFoundLinksOnce(context: Context, productId: Long, fromGoogle: Set<String>) {
        val p = prefs(context)
        if (p.getBoolean("links_cleaned_$productId", false)) return
        val all = p.getString("links_$productId", null)?.let(::JSONObject)
        if (all != null) {
            val keep = fromGoogle.map { TrustedShops.key(it) }.toSet()
            all.keys().asSequence().toList().filter { TrustedShops.key(it) !in keep }.forEach { all.remove(it) }
        }
        p.edit {
            if (all != null) putString("links_$productId", all.toString())
            putBoolean("links_cleaned_$productId", true)
        }
    }

    fun forgetFoundLink(context: Context, productId: Long, shop: String) {
        val all = prefs(context).getString("found_links_$productId", null)?.let(::JSONObject) ?: return
        all.remove(TrustedShops.key(shop))
        prefs(context).edit { putString("found_links_$productId", all.toString()) }
    }

    /**
     * Shop pages read as another colour or another product than this one (Galaxus's page from Google for the pink
     * printer, where the black one was wanted): the Buy button never opens them.
     */
    fun saveWrongLinks(context: Context, productId: Long, links: Collection<String>) {
        if (links.isEmpty()) return
        val known = prefs(context).getStringSet("wrong_links_$productId", null).orEmpty()
        if (known.containsAll(links)) return
        prefs(context).edit { putStringSet("wrong_links_$productId", known + links) }
    }

    /** The page of a shop the last check read as this product (its price or sold out): what the Buy button opens. */
    fun saveCheckedLinks(context: Context, productId: Long, links: Map<String, String>) {
        if (links.isEmpty()) return
        val all = prefs(context).getString("checked_links_$productId", null)?.let(::JSONObject) ?: JSONObject()
        links.forEach { (shop, link) -> all.put(TrustedShops.key(shop), link) }
        prefs(context).edit { putString("checked_links_$productId", all.toString()) }
    }

    fun checkedLink(context: Context, productId: Long, shop: String): String? =
        prefs(context).getString("checked_links_$productId", null)?.let { JSONObject(it).optString(TrustedShops.key(shop)).takeIf(String::isNotBlank) }

    /** How long each step of the last check took (label to milliseconds), for the diagnosis on the price. */
    fun saveCheckSteps(context: Context, productId: Long, steps: List<Pair<String, Long>>) =
        prefs(context).edit { putString("check_steps_$productId", steps.joinToString("\n") { (label, ms) -> "$label\t$ms" }) }

    fun checkSteps(context: Context, productId: Long): List<Pair<String, Long>> =
        prefs(context).getString("check_steps_$productId", null).orEmpty().lines().mapNotNull { line ->
            val parts = line.split('\t')
            parts.getOrNull(1)?.toLongOrNull()?.let { parts[0] to it }
        }

    /** The shops the last check left out (shop, why with its note), for the diagnosis on the price. */
    fun saveLeftOut(context: Context, productId: Long, shops: List<Pair<String, String>>) =
        prefs(context).edit { putString("left_out_$productId", JSONArray(shops.map { (shop, why) -> JSONArray(listOf(shop, why)) }).toString()) }

    fun leftOut(context: Context, productId: Long): List<Pair<String, String>> =
        runCatching {
            val all = JSONArray(prefs(context).getString("left_out_$productId", null) ?: return emptyList())
            (0 until all.length()).map { all.getJSONArray(it).let { a -> a.getString(0) to a.getString(1) } }
        }.getOrDefault(emptyList())

    fun isWrongLink(context: Context, productId: Long, link: String): Boolean =
        link in prefs(context).getStringSet("wrong_links_$productId", null).orEmpty()

    fun foundLink(context: Context, productId: Long, shop: String): String? =
        prefs(context).getString("found_links_$productId", null)?.let { JSONObject(it).optString(TrustedShops.key(shop)).takeIf(String::isNotBlank) }

    /**
     * Where vergelijk.be's link for a shop's offer of a product ended: the shop's page you land on when you tap it,
     * followed once per shop and product (each time counts as a click for vergelijk.be). "-" when it didn't end on
     * the shop's page: not followed again. Null: not followed yet.
     */
    fun landing(context: Context, productId: Long, shop: String): String? =
        prefs(context).getString("landings_$productId", null)?.let { JSONObject(it).optString(TrustedShops.key(shop)).takeIf(String::isNotBlank) }

    fun saveLanding(context: Context, productId: Long, shop: String, landing: String) {
        val all = prefs(context).getString("landings_$productId", null)?.let(::JSONObject) ?: JSONObject()
        prefs(context).edit { putString("landings_$productId", all.put(TrustedShops.key(shop), landing).toString()) }
    }

    /**
     * The same product on vergelijk.be, for a product followed at a shop or through Google: its price history comes
     * from there. "none:<day>" when there was none that day (looked for again the next day); null: not looked for.
     */
    fun vergelijkTwin(context: Context, productId: Long): String? = prefs(context).getString("vergelijk_twin_$productId", null)

    fun saveVergelijkTwin(context: Context, productId: Long, twin: String) {
        prefs(context).edit { putString("vergelijk_twin_$productId", twin) }
    }

    /** Shop sites whose pages only a browser can read (they keep the app's own requests out): read there at once. */
    fun browserSites(context: Context): Set<String> = prefs(context).getStringSet("browser_sites", emptySet()).orEmpty()

    fun addBrowserSite(context: Context, site: String) {
        val sites = browserSites(context)
        if (site !in sites) prefs(context).edit { putStringSet("browser_sites", sites + site) }
    }

    /** What happened to each shop at the last check (found pages, what they said): shown when it is held down. */
    fun saveShopNotes(context: Context, productId: Long, notes: Map<String, String>) {
        if (notes.isEmpty()) return
        val all = prefs(context).getString("shop_notes_$productId", null)?.let(::JSONObject) ?: JSONObject()
        notes.forEach { (shop, note) -> all.put(TrustedShops.key(shop), note) }
        prefs(context).edit { putString("shop_notes_$productId", all.toString()) }
    }

    fun shopNote(context: Context, productId: Long, shop: String): String? =
        prefs(context).getString("shop_notes_$productId", null)?.let { JSONObject(it).optString(TrustedShops.key(shop)).takeIf(String::isNotBlank) }

    /** How each shop's price of a product was checked (ShopCheck.Status), by shop: the last word for each. */
    fun saveShopStatuses(context: Context, productId: Long, statuses: Map<String, String>) {
        if (statuses.isEmpty()) return
        val all = prefs(context).getString("shop_status_$productId", null)?.let(::JSONObject) ?: JSONObject()
        statuses.forEach { (shop, status) -> all.put(TrustedShops.key(shop), status) }
        prefs(context).edit { putString("shop_status_$productId", all.toString()) }
    }

    fun shopStatus(context: Context, productId: Long, shop: String): String? =
        prefs(context).getString("shop_status_$productId", null)?.let { JSONObject(it).optString(TrustedShops.key(shop)).takeIf(String::isNotBlank) }

    /** The product's full title on Shoparize ("999 Games Patchwork"), for the Buy button's search on a shop's site. */
    fun saveShoparizeTitle(context: Context, productId: Long, title: String) =
        prefs(context).edit { putString("shoparize_title_$productId", title) }

    fun shoparizeTitle(context: Context, productId: Long): String? =
        prefs(context).getString("shoparize_title_$productId", null)?.takeIf { it.isNotBlank() }

    fun shoparizeLink(context: Context, productId: Long, shop: String): String? =
        prefs(context).getString("shoparize_links_$productId", null)?.let { JSONObject(it).optString(TrustedShops.key(shop)) }
            ?.takeIf { it.startsWith("https://") }

    /** The shops Shoparize listed at the last search, however long ago: for the Buy button, which shows what was last found. */
    fun lastShoparizeOffers(context: Context, productId: Long): List<ShopOffer>? =
        loadOffers(context, "shoparize_offers_$productId", SHOPARIZE_VERSION, null)

    /** [day] null: whatever was saved, whenever. */
    private fun loadOffers(context: Context, key: String, version: Int, day: String?): List<ShopOffer>? {
        val json = prefs(context).getString(key, null)?.let(::JSONObject) ?: return null
        if (!OfferCache.usable(json.optInt("v", 0), version, json.optString("day"), json.optString("until", ""), day)) return null
        val list = json.getJSONArray("offers")
        return (0 until list.length()).map { list.getJSONObject(it).let { o -> ShopOffer(o.getString("seller"), o.getDouble("price"), if (o.has("inStock")) o.getBoolean("inStock") else null) } }
    }

    /** Keeps a shop's page found earlier when the new search only has a token to look it up again. */
    /** What the last Google Shopping search for this product found, in words for the product page. */
    fun extraStatus(context: Context, productId: Long): String? = prefs(context).getString("extra_status_$productId", null)

    fun setExtraStatus(context: Context, productId: Long, status: String) =
        prefs(context).edit { putString("extra_status_$productId", status) }

    fun clearExtraStatus(context: Context, productId: Long) =
        prefs(context).edit { remove("extra_status_$productId") }

    fun saveLinks(context: Context, productId: Long, links: Map<String, String>) {
        val old = prefs(context).getString("links_$productId", null)?.let(::JSONObject)
        val merged = links.mapValues { (shop, link) ->
            val known = old?.optString(shop).orEmpty()
            if (link.startsWith(GoogleShopping.TOKEN) && known.startsWith("http")) known else link
        }
        prefs(context).edit { putString("links_$productId", JSONObject(merged).toString()) }
    }

    fun saveLink(context: Context, productId: Long, shop: String, link: String) {
        val all = prefs(context).getString("links_$productId", null)?.let(::JSONObject) ?: JSONObject()
        prefs(context).edit { putString("links_$productId", all.put(shop, link).toString()) }
    }

    fun link(context: Context, productId: Long, shop: String): String? =
        prefs(context).getString("links_$productId", null)?.let { JSONObject(it).optString(shop).takeIf(String::isNotBlank) }
}
