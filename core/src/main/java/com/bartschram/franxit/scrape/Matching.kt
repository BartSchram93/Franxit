package com.bartschram.franxit.scrape

/**
 * Ranks vergelijk.be search hits against what you're looking for: a typed query, or the product
 * name from another shop's page ("Sony WF-1000XM6 Zwart" from Coolblue). Accessories ("Hoes
 * geschikt voor Sony WF-1000XM6") go to the bottom unless you were looking for one.
 */
object Matching {

    private val ACCESSORY = listOf(
        "geschikt voor", "compatible", "suitable for", "hoes", "hoesje", "case", "cover", "sleeve", "screenprotector",
        "screen protector", "beschermfolie", "beschermglas", "tempered glass", "oordopjes voor", "eartips", "ear tips",
        "oplaadkabel", "kabel voor", "adapter voor", "houder", "standaard voor", "skin", "sticker",
    )

    private fun words(text: String): Set<String> =
        SHORT_NAMES.fold(text.lowercase()) { t, (short, long) -> short.replace(t, long) }
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.toSet()

    /** Short names shops write for the same thing: "PS5" is a "PlayStation 5" (Fnac's PS5 Pro next to vergelijk.be's). */
    private val SHORT_NAMES = listOf(
        Regex("""\bps\s?(\d)\b""") to "playstation $1",
        Regex("""\bplaystation(\d)\b""") to "playstation $1",
    )

    private fun isAccessory(text: String): Boolean = text.lowercase().let { t -> ACCESSORY.any { it in t } }

    private val MULTIPLIER = Regex("""(?<![\w.,])(\d{1,2})\s?[x×](?!\w)""", RegexOption.IGNORE_CASE)
    private val SET_OF = Regex("""\b(?:set|pack|verpakking|doos)\s+(?:van|of|de)\s+(\d{1,2})\b|\b(\d{1,2})[\s-]?(?:pack|pak)\b""", RegexOption.IGNORE_CASE)
    private val COUNT = Regex(
        """(?<![\w.,])(\d{1,4})\s?-?(stuks|stuk|st|pcs|pieces|pièces|delig|delen|ragers|capsules|capsule|caps|tabletten|tablets|tabs|kauwtabletten|""" +
            """zakjes|sachets|rollen|wasbeurten|doekjes|billendoekjes|luiers|luierbroekjes|broekjes|vellen|pods|sticks)\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Whether [title] is another pack than [wanted]: another multipack ("2x", "set van 6") or another number of
     * pieces ("60 stuks" isn't "100 stuks", "110 wasbeurten" isn't "200"). A count only counts when both name
     * one: a title without a count could be either.
     */
    fun otherPack(title: String, wanted: String): Boolean {
        if (multipliers(title) != multipliers(wanted)) return true
        val want = counts(wanted)
        val have = counts(title)
        return want.isNotEmpty() && have.isNotEmpty() && want.none { it in have }
    }

    /** The words of [text] that say which pack it is: "138 Luierbroekjes", "2x", "set van 6". */
    fun packPhrases(text: String): List<String> =
        (COUNT.findAll(text) + SET_OF.findAll(text) +
            MULTIPLIER.findAll(text).filter { (it.groupValues[1].toIntOrNull() ?: 0) in 2..12 })
            .map { it.value.trim() }.distinct().toList()

    /**
     * [short] with the pack its [full] name names and [short] leaves out: "Pampers Baby-Dry Pants Maat 6" with
     * "138 Luierbroekjes" from "Pampers Baby-Dry Pants Maat 6, 138 Luierbroekjes, 14-19kg Maandbox". Without it,
     * the pack of 160 looks like the same product.
     */
    fun withPack(short: String, full: String): String {
        val missing = packPhrases(full).filter { !short.contains(it, ignoreCase = true) }
        return (listOf(short.trim()) + missing).joinToString(" ")
    }

    /** How many pieces a text names ("60 Stuks", "6 ragers", "200 wasbeurten", "12-delig"). */
    fun counts(text: String): Set<Int> = COUNT.findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.toSet()

    /**
     * The multipacks a text names: "2x Dash …" and "… 2 X 5kg" are both a 2. Only 2 to 12: a larger number
     * before an "x" is a size ("65 x 45 cm"), and "1x" is just the product.
     */
    fun multipliers(text: String): Set<Int> =
        (MULTIPLIER.findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() } +
            SET_OF.findAll(text).mapNotNull { (it.groupValues[1].ifEmpty { it.groupValues[2] }).toIntOrNull() })
            .filter { it in 2..12 }.toSet()

    /**
     * Whether a page still shows the product you track: titles change a little over time ("Zwart"
     * added), but share most words. A different product (Pokémon cards for a piano bench) doesn't.
     */
    fun isStillTheSame(tracked: String, page: String): Boolean {
        val a = words(tracked)
        val b = words(page)
        if (a.isEmpty() || b.isEmpty()) return true
        return a.count { it in b }.toDouble() / minOf(a.size, b.size) >= 0.5
    }

    /** How well [title] fits [wanted]: mostly how many of its words [wanted] has, then the reverse. */
    fun score(title: String, wanted: String): Double {
        val have = words(title)
        val want = words(wanted)
        if (have.isEmpty() || want.isEmpty()) return 0.0
        val titleInWanted = have.count { it in want }.toDouble() / have.size
        val wantedInTitle = want.count { it in have }.toDouble() / want.size
        val accessory = if (isAccessory(title) && !isAccessory(wanted)) 1.0 else 0.0
        // Another pack or another number of pieces ("60 stuks" for "100 stuks") goes down like an accessory.
        val otherPack = if (otherPack(title, wanted)) 1.0 else 0.0
        // A sibling model ("Aqua 10 Ultra Roller" for "Aqua 10 Roller") goes down too: the search lists it last.
        val otherModel = if (otherTier(title, wanted)) 1.0 else 0.0
        return titleInWanted + wantedInTitle / 2 - accessory - otherPack - otherModel
    }

    /**
     * Whether a search result is the product you're after: most of your words are in its title,
     * and it isn't an accessory (unless you're looking for one).
     */
    fun isSameProduct(title: String, wanted: String, lenient: Boolean = false): Boolean {
        // A screen size in the name ("14,3"", "10.95 inch") is no part of what shops call the product.
        val want = words(wanted.replace(SIZE, " "))
        if (want.isEmpty()) return false
        // A multipack is another product with another price than the single pack ("2x Dash … 2 x 5kg" against
        // "Dash … 5,5 kg"), also when the price check would let it pass: both must name the same packs.
        if (otherPack(title, wanted)) return false
        // A big, reliable shop often sells the product with a case or stylus ("TCL NXTPAPER 14 - 8GB - Grijs + Flip Case
        // & Stylus"): fine. A loose accessory is kept out by the price check (50-200% of the usual price), not by its title.
        if (!lenient) {
            if (isAccessory(title) && !isAccessory(wanted)) return false
            if (BUNDLE.containsMatchIn(title) && !BUNDLE.containsMatchIn(wanted)) return false
        }
        val have = words(title)
        // The brand (first word) must be there.
        val brand = wanted.trim().split(Regex("\\s+")).first().lowercase().filter { it.isLetterOrDigit() }
        if (brand.isNotEmpty() && brand !in have) return false
        // Model codes (letters and digits: kb200b, 1000xm6) must all match, and the title may not
        // name a different one (kb210b): that's a related product, not this one.
        // Compared without spaces and dashes, so "KB 200B" and "KB200B" are the same code.
        val wantCodes = want.filter(::isModelCode)
        val haveCompact = compact(title)
        val wantCompact = compact(wanted)
        if (!wantCodes.all { it in haveCompact }) return false
        // The same product in another colour (a black watch for the silver one) is not this product.
        if (otherColour(title, wanted)) return false
        // A title without a colour still counts (shops often leave it out): the shop's own page is checked for it.
        // Another edition of it ("Patchwork Express", "Patchwork Doodle", an expansion) is another product at
        // another price: €20.99 at Fnac for "Patchwork" was one.
        if (otherEdition(title, wanted)) return false
        // The same game for another console.
        if (otherPlatform(title, wanted)) return false
        // Specs ("8GB", "256gb", "6000mah") aren't model codes: shops add them to titles, they don't make another product.
        if (have.filter { isModelCode(it) && !isSpec(it) }.any { it !in wantCompact }) return false
        // Numbers in the name must be in the title too: "TCL Smartphone 60 SE Nxtpaper 5G" isn't the
        // "TCL Nxtpaper 14", though it shares two of its three words.
        if (want.filter { w -> w.all(Char::isDigit) }.any { it !in have }) return false
        // Without a model code, most of the words have to match.
        return wantCodes.isNotEmpty() || want.count { it in have }.toDouble() / want.size >= 0.6
    }

    /** Words that make another edition of a product: smaller, bigger, for children, an expansion. */
    private val EDITION = Regex(
        """\b(express|doodle|junior|kids|kinderversie|deluxe|uitbreiding|uitbreidingsset|expansion|extension|erweiterung|""" +
            """reiseditie|reisversie|reisspel|travel edition|big box|jubileumeditie|anniversary edition|starter ?set|""" +
            // A model's business or Mac version is another product at another price (MX Master 4 for Business: € 109,99).
            """for business|business|for mac|voor mac|pour mac)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Whether [title] names an edition [wanted] doesn't ("Patchwork Express" for "Patchwork"). */
    fun otherEdition(title: String, wanted: String): Boolean {
        val want = EDITION.findAll(wanted).map { it.value.lowercase() }.toSet()
        // "RAM-uitbreiding", "geheugenuitbreiding", "expandable storage": a device's memory, not an expansion of a game
        // (Amazon's "TCL-NXTPAPER-Octa-Core-RAM-uitbreiding-geheugen" was passed over as another edition).
        val memory = MEMORY.containsMatchIn(title)
        return EDITION.findAll(title).any { it.value.lowercase() !in want && !(memory && it.value.lowercase() in EXPANSION) }
    }

    private val MEMORY = Regex("""\b(ram|geheugen|opslag|storage|memory|micro ?sd|speicher|stockage|mémoire)\b""", RegexOption.IGNORE_CASE)
    private val EXPANSION = setOf("uitbreiding", "expansion", "extension", "erweiterung")

    /** Colour words in Dutch, English and French, each to one colour. */
    private val COLOURS = mapOf(
        "zwart" to "black", "black" to "black", "noir" to "black",
        "wit" to "white", "white" to "white", "blanc" to "white",
        "zilver" to "silver", "zilverkleurig" to "silver", "silver" to "silver", "argent" to "silver",
        "grijs" to "grey", "grey" to "grey", "gray" to "grey", "gris" to "grey",
        "blauw" to "blue", "blue" to "blue", "bleu" to "blue",
        "rood" to "red", "red" to "red", "rouge" to "red",
        "groen" to "green", "green" to "green", "vert" to "green",
        "goud" to "gold", "goudkleurig" to "gold", "gold" to "gold",
        "roze" to "pink", "pink" to "pink", "rose" to "pink",
        "paars" to "purple", "purple" to "purple", "violet" to "purple",
        "bruin" to "brown", "brown" to "brown", "brun" to "brown",
        "oranje" to "orange", "orange" to "orange",
        "geel" to "yellow", "yellow" to "yellow", "jaune" to "yellow",
    )

    private fun colours(text: String): Set<String> = words(text).mapNotNull(::colourOf).toSet()

    /**
     * A word's colour: a colour word itself, or a shade of one ("olijfgroen" is green, "donkerblauw" blue,
     * "lichtgrijs" grey, "roségoud" gold), and olive as green.
     */
    private fun colourOf(word: String): String? {
        COLOURS[word]?.let { return it }
        if (word == "olijf" || word == "olive") return "green"
        return SHADE_ENDINGS.firstOrNull { word.length > it.length + 2 && word.endsWith(it) }?.let { COLOURS[it] }
    }

    /** Colour words a shade ends in (not "wit", too short to tell apart from other words' endings). */
    private val SHADE_ENDINGS = listOf("groen", "zwart", "blauw", "grijs", "rood", "geel", "bruin", "roze", "paars", "oranje", "zilver", "goud")

    /**
     * Whether [title] adds a bundle or an accessory that [wanted] doesn't name ("… Ocarina of Time + BlueBuilt
     * Beschermhoes" for the console alone): a shop's page of that has another price than the product.
     */
    fun addsBundleOrAccessory(title: String, wanted: String): Boolean =
        (isAccessory(title) && !isAccessory(wanted)) || (BUNDLE.containsMatchIn(title) && !BUNDLE.containsMatchIn(wanted))

    /** The colour words of a name as it writes them ("zwart"), to search with. */
    fun colourWords(text: String): List<String> = words(text).filter { colourOf(it) != null }

    /** True when both name a colour and have none in common: the same model, another colour. */
    fun otherColour(title: String, wanted: String): Boolean {
        val w = colours(wanted)
        val t = colours(title)
        return w.isNotEmpty() && t.isNotEmpty() && w.none { it in t }
    }

    /**
     * For a shop Google groups under the product (titles aren't matched there): true when its title is
     * clearly another variant: another colour, or (when your name has a model code) a title without that code.
     */
    fun isOtherVariant(title: String, wanted: String): Boolean {
        if (otherColour(title, wanted) || otherPlatform(title, wanted)) return true
        val wantCodes = words(wanted.replace(SIZE, " ")).filter(::isModelCode)
        // With a model code in the name, a shop's title has to carry it too: a watch is told from its sibling by that code.
        return wantCodes.isNotEmpty() && !wantCodes.all { it in compact(title) }
    }

    private val SIZE = Regex("""\d+([.,]\d+)?\s?("|″|”|''|-?inch\b|-?cm\b)|\d+[.,]\d+""", RegexOption.IGNORE_CASE)

    /**
     * Whether a shop's [title] on Google's page for a product is clearly another product: Google groups related
     * products under one ("Nintendo Switch 2 (2026) + Pokémon Legends: Z-A" at Coolblue under the Switch 2 Zelda
     * Edition). Lenient, as a shop may write the product otherwise (bol.com's "HCKB-200B" for the KB200B): never
     * when it carries the name's model code; otherwise another when it shares little of the name (under 40% of its
     * words) and names two or more things the name doesn't.
     */
    fun isOtherProduct(title: String, wanted: String): Boolean {
        if (title.isBlank()) return false
        if (otherTier(title, wanted) || otherSpecs(title, wanted) || otherModelCode(title, wanted) || otherPlatform(title, wanted)) return true
        val want = words(wanted)
        if (want.filter(::isModelCode).any { it in compact(title) }) return false
        // Not by a "+" or an edition word: a shop's title adds a case and stylus to a tablet ("TCL NXTPAPER 14 + Flip
        // Case"), or writes the edition in English ("40th Anniversary Edition" for "40-jarig jubileum").
        val have = words(title)
        val shared = want.count { it in have }.toDouble() / want.size.coerceAtLeast(1)
        return shared < 0.4 && have.count { it !in want }.let { it >= 2 }
    }

    /** The words in a shop page's address ("…/nintendo-switch-2-2026-pokemon-legends-z-a/…"), when they read as a title. */
    fun titleFromLink(link: String): String? {
        val path = runCatching { java.net.URI(link).path }.getOrNull().orEmpty()
        val slug = path.split('/').filter { it.isNotBlank() }.maxByOrNull { part -> part.count { it == '-' } } ?: return null
        val words = slug.removeSuffix(".html").split('-').filter { it.isNotBlank() }
        return words.takeIf { list -> list.count { w -> w.any(Char::isLetter) } >= 3 }?.joinToString(" ")
    }

    /**
     * Words that make a sibling model of the same line: "Dreame Aqua 10 Ultra Roller Complete" is not the "Aqua 10
     * Roller" (€ 649 against € 899 at Vanden Borre), an "iPhone 15 Pro" not an "iPhone 15". ("Complete" is no such
     * word: it is how Belgium names the Aqua10 Ultra Roller.)
     */
    private val TIERS = setOf("ultra", "pro", "max", "plus", "mini", "lite")

    /**
     * The game platforms a text names: PlayStation 4 or 5, Xbox One or Series, Switch or Switch 2. A game for another
     * platform is another product (Galaxus' "Ratchet & Clank PS4" at € 20,53 for "Ratchet & Clank Rift Apart PS5").
     */
    private fun platforms(text: String): Set<String> {
        val t = SHORT_NAMES.fold(text.lowercase()) { acc, (short, long) -> short.replace(acc, long) }
        val found = mutableSetOf<String>()
        Regex("""\bplaystation\s?([1-5])\b""").findAll(t).forEach { found += "ps" + it.groupValues[1] }
        Regex("""\bxbox\s?(one|series|360)\b""").findAll(t).forEach { found += "xbox " + it.groupValues[1] }
        // "Switch" alone only after "Nintendo" (a light switch is no console); "Switch 2" always.
        Regex("""\bnintendo\s?switch(?!\s?\d)""").findAll(t).forEach { found += "switch" }
        Regex("""\bswitch\s?2\b""").findAll(t).forEach { found += "switch2" }
        return found
    }

    /** True when both name a game platform and none is the same: a PS4 game is not the PS5 one. */
    fun otherPlatform(title: String, wanted: String): Boolean {
        val t = platforms(title)
        val w = platforms(wanted)
        return t.isNotEmpty() && w.isNotEmpty() && t.none { it in w }
    }

    /** True when one names a tier word ([TIERS]) the other doesn't have. */
    fun otherTier(title: String, wanted: String): Boolean {
        val t = words(title).filter { it in TIERS }.toSet()
        val w = words(wanted).filter { it in TIERS }.toSet()
        return t != w
    }

    /** A model code of a few letters and a number, written together or apart: "DG-335", "ES 335", "CP1500". */
    private val MODEL_CODE = Regex("""\b([a-z]{1,4})[\s-]?(\d{2,5})(?!\d)""", RegexOption.IGNORE_CASE)

    /** Letters that are units or words before a number, not a model's letters ("256 GB", "nr 5"). */
    private val NOT_A_MODEL = setOf("gb", "tb", "mb", "kb", "cm", "mm", "m", "kg", "g", "mah", "hz", "khz", "w", "kw", "v", "x", "nr", "no", "ip", "usb", "hd", "uhd", "fhd", "eur", "pk", "pc", "for", "and", "met", "en", "de", "the", "of", "van", "voor")

    private fun modelCodes(text: String) = MODEL_CODE.findAll(text)
        .filter { it.groupValues[1].lowercase() !in NOT_A_MODEL }
        .map { it.groupValues[1].lowercase() + it.groupValues[2] }.toSet()

    /**
     * True when both name a model code and none is the same: "Epiphone ES-335" is not the "Epiphone DG-335" (Dave
     * Grohl's signature model), though they share the brand and the number.
     */
    fun otherModelCode(title: String, wanted: String): Boolean {
        val w = modelCodes(wanted)
        val t = modelCodes(title)
        return w.isNotEmpty() && t.isNotEmpty() && w.none { it in t }
    }

    private val GIGABYTES = Regex("""(\d+)\s?(gb|tb)\b""", RegexOption.IGNORE_CASE)
    private val INCHES = Regex("""(\d{1,2}(?:[.,]\d)?)\s?(?:inch|in\b|"|''|´´|”|″|-inch)""", RegexOption.IGNORE_CASE)

    // (A terabyte as 1000 and as 1024 gigabytes: shops write "1TB" and "1024GB" for the same.)
    private fun gigabytes(text: String) = GIGABYTES.findAll(text).flatMap { m ->
        val n = m.groupValues[1].toIntOrNull() ?: 0
        if (m.groupValues[2].equals("tb", ignoreCase = true)) listOf(n * 1000, n * 1024) else listOf(n)
    }.toSet()

    private fun inches(text: String) = INCHES.findAll(text).mapNotNull { it.groupValues[1].replace(',', '.').toDoubleOrNull() }.toSet()

    /**
     * True when both name a memory size or a screen size and have none in common: "4GB/128GB 11´´" is not the
     * "14 inch - 8GB RAM 256GB" one (Techinn's 11-inch TCL NXTPAPER next to the 14-inch).
     */
    /**
     * Whether a shop's own [title] for its offer is clearly another product than [wanted]: another colour, tier,
     * memory or screen size, model code or edition. Only those clear signs: a shop writes the same product its own
     * way ("Awesome Gray" for "grijs").
     */
    fun isClearlyOther(title: String, wanted: String): Boolean =
        otherColour(title, wanted) || otherTier(title, wanted) || otherSpecs(title, wanted) ||
            otherModelCode(title, wanted) || otherEdition(title, wanted) || otherPlatform(title, wanted)

    fun otherSpecs(title: String, wanted: String): Boolean {
        val tg = gigabytes(title)
        val wg = gigabytes(wanted)
        if (tg.isNotEmpty() && wg.isNotEmpty() && tg.none { it in wg }) return true
        val ti = inches(title)
        val wi = inches(wanted)
        return ti.isNotEmpty() && wi.isNotEmpty() && ti.none { t -> wi.any { kotlin.math.abs(it - t) < 0.15 } }
    }

    private val BUNDLE = Regex("""\s\+\s|\bbundel\b|\bbundle\b|\bset met\b|\bincl\.?\b|\binclusief\b""", RegexOption.IGNORE_CASE)

    private fun compact(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

    private val SPEC = Regex("""\d+(gb|tb|mb|mah|hz|ghz|mm|cm|inch|mp|kg|ml|w|v|wh)""")

    private fun isSpec(word: String) = SPEC.matches(word)

    private fun isModelCode(word: String) = word.length >= 3 && word.any(Char::isDigit) && word.any(Char::isLetter)

    /** [hits] best match first; ties keep vergelijk.be's order. */
    fun rank(hits: List<VergelijkSearch.Hit>, wanted: String): List<VergelijkSearch.Hit> =
        hits.sortedByDescending { score(it.title, wanted) }

    /**
     * The one hit that clearly is [wanted]: every word of its title appears in [wanted]
     * (vergelijk.be titles are short: "WF-1000XM6 Zwart"), it isn't an accessory, and no other
     * hit fits as well. Null when that's not clear-cut.
     */
    /** Words that don't tell one model from another: "Pixel 11 Pro 256GB Zwart 5G" is "Google Pixel 11 Pro 256GB Zwart EU". */
    private val NOT_TELLING_APART = setOf("5g", "4g", "lte", "dual", "sim", "esim", "nano", "wifi", "wi", "fi", "eu", "smartphone", "gsm")

    fun clearMatch(hits: List<VergelijkSearch.Hit>, wanted: String): VergelijkSearch.Hit? {
        val want = words(wanted)
        val full = hits.filter { hit ->
            // Words every model has that a shop leaves out ("5G", "Dual SIM"): not held against a hit.
            val have = words(hit.title) - NOT_TELLING_APART
            have.isNotEmpty() && have.all { it in want } && !(isAccessory(hit.title) && !isAccessory(wanted))
        }
        // Several hits fully inside the name (e.g. "WF-1000XM6" and "WF-1000XM6 Zwart"): the one
        // with the most words is the most specific, if only one has that many.
        val most = full.maxOfOrNull { words(it.title).size } ?: return null
        return full.filter { words(it.title).size == most }.singleOrNull()
    }
}
