package com.bartschram.franxit.scrape

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchingTest {

    private fun hit(title: String) = VergelijkSearch.Hit(title, "https://www.vergelijk.be/x/${title.hashCode()}/", null)

    // What vergelijk.be returned for "Sony WF-1000XM6".
    private val sony = listOf(
        hit("Hoes geschikt voor Sony WF-1000XM6 - Siliconen cover"),
        hit("Hoes geschikt voor Sony WF-1000XM6 - Siliconen case"),
        hit("WF-1000XM6 Zwart"),
        hit("WF-1000XM6 Zilver"),
        hit("WF-1000XM6 Draadloze Bluetooth-koptelefoon met ruisonderdrukking"),
    )

    @Test
    fun picksTheSameColourAsTheShop() {
        assertEquals("WF-1000XM6 Zwart", Matching.clearMatch(sony, "Sony WF-1000XM6 Zwart")?.title)
        assertEquals("WF-1000XM6 Zilver", Matching.clearMatch(sony, "Sony WF-1000XM6 Zilver")?.title)
    }

    @Test
    fun noPickWhenItIsNotClear() {
        // Without a colour, black and silver fit equally well.
        assertNull(Matching.clearMatch(sony, "Sony WF-1000XM6"))
    }

    @Test
    fun accessoriesGoToTheBottom() {
        val ranked = Matching.rank(sony, "Sony WF-1000XM6")
        assertEquals(listOf("WF-1000XM6 Zwart", "WF-1000XM6 Zilver"), ranked.take(2).map { it.title })
        assertEquals(true, ranked.takeLast(2).all { it.title.startsWith("Hoes") })
    }

    @Test
    fun accessoriesStayWhenYouLookForOne() {
        assertEquals(true, Matching.rank(sony, "hoes Sony WF-1000XM6").first().title.startsWith("Hoes"))
    }

    @Test
    fun aPageStillShowsTheTrackedProduct() {
        assertTrue(Matching.isStillTheSame("Hercules KB200B keyboardbank", "Hercules Stands KB200B keyboardbank zwart"))
        assertFalse(Matching.isStillTheSame("Hercules KB200B keyboardbank", "Pokémon Scarlet & Violet Booster Box"))
    }

    @Test
    fun theNumberInTheNameMustMatch() {
        assertFalse(Matching.isSameProduct("TCL Smartphone 60 Se Nxtpaper 5g", "TCL Nxtpaper 14"))
        assertTrue(Matching.isSameProduct("TCL NXTPAPER 14 (14.3\") tablet", "TCL Nxtpaper 14"))
    }

    @Test
    fun aScreenSizeInTheNameIsNotRequiredInTheTitle() {
        assertTrue(Matching.isSameProduct("TCL NXTPAPER 14", "TCL NXTPAPER 14 14,3\""))
        assertTrue(Matching.isSameProduct("TCL NXTPAPER 14", "TCL NXTPAPER 14 14.3 inch"))
        // Other models still differ by their number.
        assertFalse(Matching.isSameProduct("TCL Smartphone 60 Se Nxtpaper 5g", "TCL NXTPAPER 14 14,3\""))
    }

    @Test
    fun aReliableShopMaySellItWithACaseAndStylus() {
        val title = "TCL NXTPAPER 14 - 14 inch - 8GB RAM 256GB - Grijs + Flip Case & Stylus"
        assertFalse(Matching.isSameProduct(title, "TCL Nxtpaper 14"))
        assertTrue(Matching.isSameProduct(title, "TCL Nxtpaper 14", lenient = true))
        // The title may name a case; a loose case is kept out by its price (see ExtraShopPrices), not by its title.
        assertTrue(Matching.isSameProduct("Flip Case voor TCL NXTPAPER 14", "TCL Nxtpaper 14", lenient = true))
        assertFalse(com.bartschram.franxit.data.ExtraShopPrices.plausible(23.49, 349.0, reliable = true))
    }

    @Test
    fun storageAndOtherSpecsInATitleDoNotMakeItAnotherProduct() {
        assertTrue(Matching.isSameProduct("TCL E-reader Tablet - 14.3 inch - NXTPAPER 14 - 8GB RAM 256GB - Grijs", "TCL Nxtpaper 14"))
        assertTrue(Matching.isSameProduct("TCL NXTPAPER 14 Tablet 8GB 256GB WiFi", "TCL Nxtpaper 14"))
        // A different model code still is another product.
        assertFalse(Matching.isSameProduct("Hercules KB210B keyboardbank 8GB", "Hercules KB200B"))
    }

    @Test
    fun anotherColourIsAnotherProduct() {
        val wanted = "Casio G-shock G-steel Heren Horloge Zilverkleurig GM-2100YM-8AER"
        assertFalse(Matching.isSameProduct("Casio G-Shock G-Steel Heren Horloge Zwart", wanted))
        assertTrue(Matching.isSameProduct("Casio G-Shock GM-2100YM-8AER Heren Horloge Zilverkleurig", wanted))
    }

    @Test
    fun aShopGoogleGroupsMustCarryTheModelCodeAndTheColour() {
        val wanted = "Casio G-shock G-steel Heren Horloge Zilverkleurig GM-2100YM-8AER"
        assertTrue(Matching.isOtherVariant("Casio G-Shock GM-2100-1AER zwart", wanted))
        assertTrue(Matching.isOtherVariant("Casio G-Shock Heren Horloge Zwart", wanted))
        assertTrue(Matching.isOtherVariant("Casio G-Shock Heren Horloge", wanted))
        assertFalse(Matching.isOtherVariant("Casio G-SHOCK GM-2100YM-8AER", wanted))
        // Without a model code in the name, titles are not held to one.
        assertFalse(Matching.isOtherVariant("TCL e-reader tablet 14.3 inch NXTPAPER 14", "TCL Nxtpaper 14"))
    }

    @Test
    fun aSinglePackIsNotTheMultipack() {
        val wanted = "Dash 2x Waspoeder Alpenfris - 2 x 5kg - 200 wasbeurten - Voordeelverpakking -2 stuks"
        // The 5,5 kg pack bol.com lists for less: another product, also when bundles are allowed.
        assertEquals(false, Matching.isSameProduct("Dash XXL PACK Alpenfris Universeel Waspoeder - 5,5 kg (110 Wasbeurten )", wanted, lenient = true))
        assertEquals(true, Matching.isSameProduct("2x Dash Waspoeder Alpenfris - 2 X 5kg - 200 Wasbeurten", wanted, lenient = true))
    }

    @Test
    fun aMultipackIsNotTheSinglePack() {
        assertEquals(false, Matching.isSameProduct("2x Dash Waspoeder Alpenfris 5kg", "Dash Waspoeder Alpenfris 5kg", lenient = true))
        assertEquals(true, Matching.isSameProduct("Dash Waspoeder Alpenfris 5kg - 100 wasbeurten", "Dash Waspoeder Alpenfris 5kg", lenient = true))
    }

    @Test
    fun anotherNumberOfPiecesIsAnotherProduct() {
        assertEquals(false, Matching.isSameProduct("Gladi Tiles 60 Stuks - Magnetisch Speelgoed", "Gladi Tiles 100 stuks", lenient = true))
        assertEquals(true, Matching.isSameProduct("Gladi Tiles 100 Stuks - Magnetisch Speelgoed", "Gladi Tiles 100 stuks", lenient = true))
        // Another number of pieces, even when the wanted number appears elsewhere in the title.
        assertEquals(false, Matching.isSameProduct("Gladi Tiles 60 Stuks - 100% veilig", "Gladi Tiles 100 stuks", lenient = true))
        assertEquals(false, Matching.isSameProduct("Dash Waspoeder Alpenfris - 110 Wasbeurten", "Dash Waspoeder Alpenfris - 200 wasbeurten", lenient = true))
    }

    @Test
    fun aSetOfSeveralIsAMultipack() {
        assertEquals(setOf(6), Matching.multipliers("Interprox Mini Conical - Rood - PHD 1, 2 Mm - 6 Ragers - Set Van 6"))
        assertEquals(setOf(3), Matching.multipliers("Lenor 3-pack"))
        assertEquals(false, Matching.isSameProduct("Interprox Mini Conical - Rood - PHD 1, 2 Mm - 6 Ragers - Set Van 6 - V", "Interprox Ragers Mini Conical Rood PHD 1.2 mm - 6 stuks", lenient = true))
        assertEquals(true, Matching.isSameProduct("Interprox Ragers Mini Conical Rood PHD 1.2 6 Stuks", "Interprox Ragers Mini Conical Rood PHD 1.2 mm - 6 stuks"))
    }

    @Test
    fun anotherPackGoesDownTheList() {
        val hits = listOf(
            VergelijkSearch.Hit("Magnetic Tiles - Magnetisch Speelgoed - 60 Stuks", "https://www.vergelijk.be/a_1000001/", null),
            VergelijkSearch.Hit("Magnetic Tiles - Magnetisch Speelgoed - 100 Stuks", "https://www.vergelijk.be/b_1000002/", null),
        )
        assertEquals("https://www.vergelijk.be/b_1000002/", Matching.rank(hits, "Gladi Magnetic Tiles 100 stuks Magnetisch Speelgoed").first().url)
    }

    @Test
    fun theShortNameKeepsThePackOfTheFullName() {
        val full = "Pampers Baby-Dry Pants Maat 6, 138 Luierbroekjes, 14-19kg Maandbox"
        assertEquals("Pampers Baby-Dry Pants Maat 6 138 Luierbroekjes", Matching.withPack("Pampers Baby-Dry Pants Maat 6", full))
        // Nothing to add when the short name has it already, or the full name names no pack.
        assertEquals("Dash 2x Waspoeder", Matching.withPack("Dash 2x Waspoeder", "Dash 2x Waspoeder, Alpenfris"))
        assertEquals("Sony WH-1000XM6", Matching.withPack("Sony WH-1000XM6", "Sony WH-1000XM6, Zwart"))
    }

    @Test
    fun anotherNumberOfDiaperPantsIsAnotherPack() {
        val wanted = Matching.withPack("Pampers Baby-Dry Pants Maat 6", "Pampers Baby-Dry Pants Maat 6, 138 Luierbroekjes, 14-19kg Maandbox")
        assertEquals(false, Matching.isSameProduct("Pampers Baby-Dry Pants Maat 6 - 160 Luierbroekjes - Maandbox", wanted, lenient = true))
        assertEquals(true, Matching.isSameProduct("Pampers Baby-Dry Pants Maat 6 - 138 luierbroekjes - 14-19 kg", wanted, lenient = true))
    }

    @Test
    fun anotherEditionIsAnotherProduct() {
        // €20.99 at Fnac for "Patchwork" (€48.99 for the game itself).
        assertFalse(Matching.isSameProduct("Patchwork Express - Bordspel", "Patchwork"))
        assertFalse(Matching.isSameProduct("Patchwork Doodle", "Patchwork", lenient = true))
        assertFalse(Matching.isSameProduct("Catan Uitbreiding Zeevaarders", "Catan"))
        assertTrue(Matching.isSameProduct("Patchwork - Bordspel - 999 Games", "Patchwork"))
        assertTrue(Matching.isSameProduct("Patchwork Express", "Patchwork Express"))
    }

    @Test
    fun googleGroupsRelatedProductsUnderOne() {
        val zelda = "Nintendo Console Switch 2 Limited Edition 40-jarig jubileum The Legend of Zelda"
        // Coolblue's € 514 under the Zelda Edition was this bundle.
        assertTrue(Matching.isOtherProduct("Nintendo Switch 2 (2026) + Pokémon Legends: Z-A", zelda))
        assertTrue(Matching.isOtherProduct(Matching.titleFromLink("https://www.coolblue.be/en/product/971234/nintendo-switch-2-2026-pokemon-legends-z-a.html")!!, zelda))
        // The edition itself, written otherwise, stays.
        assertFalse(Matching.isOtherProduct("Nintendo Switch 2 - The Legend of Zelda 40th Anniversary Edition", zelda))
        // A shop's own way of writing the model stays: bol.com's "HCKB-200B" for the KB200B.
        assertFalse(Matching.isOtherProduct("Hercules HCKB-200B Keyboardbank", "Hercules KB200B keyboardbank"))
        assertFalse(Matching.isOtherProduct("", zelda))
        assertNull(Matching.titleFromLink("https://www.bol.com/be/nl/p/9300000238157452/"))
    }

    @Test
    fun aNameWithAColourKeepsOutTitlesOfAnother() {
        val black = "Duux Threesixty 2 Smart Elektrische Kachel Zwart"
        // Another colour is out; a title without one still counts (the shop's page tells its colour).
        assertTrue(Matching.isSameProduct("Duux Threesixty 2 Smart Elektrische Kachel", black))
        assertFalse(Matching.isSameProduct("Duux Threesixty 2 Smart Heater Gray", black))
        assertTrue(Matching.isSameProduct("Duux Threesixty 2 Smart Elektrische Kachel - Zwart", black))
        assertTrue(Matching.isSameProduct("Duux Threesixty 2 Smart Elektrische Kachel Black", black))
        // A name without a colour: as before.
        assertTrue(Matching.isSameProduct("Duux Threesixty 2 Smart Elektrische Kachel Zwart", "Duux Threesixty 2 Smart Elektrische Kachel"))
    }

    @Test
    fun aGalaxusAddressNamesItsColour() {
        // vergelijk.be's link for Galaxus landed on the pink Selphy for the black one.
        val words = Matching.titleFromLink("https://www.galaxus.be/nl/s1/product/canon-selphy-cp1500-roze-thermische-overdracht-kleur-printer-38251390")!!
        assertTrue(Matching.otherColour(words, "Canon Selphy CP1500 Zwart"))
    }

    @Test
    fun aSiblingModelIsAnotherProduct() {
        val wanted = "Dreame Aqua 10 Ultra Roller Complete - Robotstofzuiger - Met Dweilfunctie - Wit"
        assertTrue(Matching.isOtherProduct("Dreame Aqua 10 Roller White", wanted))
        assertFalse(Matching.isOtherProduct("Dreame Aqua10 Ultra Roller Complete robotstofzuiger wit", wanted.replace("Aqua 10", "Aqua10")))
        assertTrue(Matching.isOtherProduct("Apple iPhone 15 Pro 128 GB", "Apple iPhone 15 128 GB"))
        // "Complete" is the Belgian name of the same Ultra: not another model.
        assertFalse(Matching.otherTier("Dreame Aqua10 Ultra Roller", wanted))
    }

    @Test
    fun theSearchListsASiblingModelBelowTheOneAskedFor() {
        val wanted = "Dreame Aqua 10 Roller"
        assertTrue(Matching.score("Dreame Aqua 10 Roller - Robotstofzuiger - Wit", wanted) > Matching.score("Dreame Aqua 10 Ultra Roller Complete - Robotstofzuiger - Wit", wanted))
    }

    @Test
    fun anotherSizeOrMemoryIsAnotherProduct() {
        val wanted = "TCL NXTPAPER 14 - 14 inch - 8GB RAM 256GB - Grijs + Flip Case & Stylus"
        assertTrue(Matching.isOtherProduct("TCL Bundle NXT Paper 4GB/128GB 11´´ tablet", wanted))
        assertTrue(Matching.isOtherProduct("tcl bundle nxt paper 4gb 128gb 11 tablet", wanted))
        // The same tablet with only some of its specs named stays the same.
        assertFalse(Matching.otherSpecs("TCL NXTPAPER 14 256GB grijs", wanted))
        assertFalse(Matching.otherSpecs("TCL NXTPAPER 14 tablet", wanted))
        assertFalse(Matching.otherSpecs("TCL NXTPAPER 14,3\" 8 GB / 256 GB", wanted.replace("14 inch", "14,3 inch")))
    }

    @Test
    fun anotherModelCodeIsAnotherProduct() {
        assertTrue(Matching.isOtherProduct("Epiphone ES-335 laurier, Vintage Sunburst", "epiphone dg 335"))
        assertTrue(Matching.isOtherProduct("Epiphone ES-335", "Epiphone Dave Grohl DG-335 Pelham"))
        assertFalse(Matching.otherModelCode("Epiphone Dave Grohl DG335 - Iconic Electric Guitar", "epiphone dg 335"))
        assertFalse(Matching.otherModelCode("Canon Selphy CP1500 Zwart", "Canon Selphy CP1500"))
        assertFalse(Matching.otherModelCode("Rowenta RO3134EA", "Rowenta RO3134"))
        // Units aren't model codes.
        assertFalse(Matching.otherModelCode("TCL NXTPAPER 14 256 GB", "TCL NXTPAPER 14 8GB 256GB"))
    }

    @Test
    fun aShopsOwnTitleOnVergelijkTellsAnotherProduct() {
        val name = "TCL NXTPAPER 14 - 14 inch - 8GB RAM 256GB - Grijs + Flip Case & Stylus"
        // Techinn's offer on vergelijk.be's page of the 14-inch: the 11-inch.
        assertTrue(Matching.isClearlyOther("Tcl Bundle Nxt Paper 4gb/128gb 11´´ Tablet Transparant . Ervaar de toekomst van comfortabel digitaal kijken met de TCL NXT Paper 11 table...", name))
        assertFalse(Matching.isClearlyOther("TCL NXTPAPER 14 - 14 inch - 8GB RAM 256GB - Grijs + Flip Case & Stylus", name))
        // Written otherwise, the same product.
        assertFalse(Matching.isClearlyOther("Samsung Galaxy A57 5G - 256GB - Awesome Gray", "Samsung Galaxy A57 256GB Grijs 5G"))
        assertFalse(Matching.isClearlyOther("SAMSUNG A576 Galaxy A57 5G (6,7 inch - 8/256 GB) grijs", "Samsung Galaxy A57 256GB Grijs 5G"))
        assertTrue(Matching.isClearlyOther("Samsung Galaxy A57 5G - 128GB - Awesome Gray", "Samsung Galaxy A57 256GB Grijs 5G"))
    }

    @Test
    fun aShadeIsItsColour() {
        // Olive green is green: not another colour than "Groen", but another than "Zwart".
        assertFalse(Matching.otherColour("Rugzak 20L Olijfgroen", "Rugzak 20L Groen"))
        assertTrue(Matching.otherColour("Rugzak 20L Olijfgroen", "Rugzak 20L Zwart"))
        assertFalse(Matching.otherColour("Rugzak 20L Olive", "Rugzak 20L Groen"))
        assertFalse(Matching.otherColour("Jas Donkerblauw", "Jas Blauw"))
        assertTrue(Matching.otherColour("Jas Lichtgrijs", "Jas Blauw"))
    }

    @Test
    fun aPhonesSameModelOnVergelijkDespite5G() {
        val hits = listOf(
            VergelijkSearch.Hit("Pixel 11 Pro 256GB Zwart 5G", "https://www.vergelijk.be/gsm/google/pixel_11_pro_6_3_oled_5g_dual_sim_256_gb_obsidian_mat_1293164781/", null),
            VergelijkSearch.Hit("Pixel 11 Pro 256GB Obsidian", "https://www.vergelijk.be/gsm/google/pixel_11_pro_5g_dual_sim_256_gb_6_3_obsidian_1293351614/", null),
        )
        assertEquals(hits[0], Matching.clearMatch(hits, "Google Pixel 11 Pro 256GB Zwart EU"))
        // Another memory size stays another product.
        assertEquals(null, Matching.clearMatch(hits, "Google Pixel 11 Pro 512GB Zwart"))
    }

    @Test
    fun aGameForAnotherConsoleIsAnotherProduct() {
        val wanted = "Ratchet & Clank Rift Apart PS5"
        // Galaxus' PS4 game at € 20,53 came out as the cheapest shop for the PS5 one.
        assertTrue(Matching.otherPlatform("Sony Ratchet & Clank PS4", wanted))
        assertTrue(Matching.isOtherProduct("Sony Ratchet & Clank PS4", wanted))
        assertTrue(Matching.isClearlyOther("Sony Ratchet & Clank PS4", wanted))
        assertTrue(Matching.isOtherVariant("Ratchet & Clank (PlayStation 4)", wanted))
        // Its link, the one the app had: the PS4 game, also when the page's title doesn't say.
        val link = "https://www.galaxus.be/nl/s1/product/sony-ratchet-clank-ps4-game-22929841?offertype=retail"
        assertTrue(com.bartschram.franxit.data.ShopCheck.isElsewhere(link, wanted))
        assertFalse(com.bartschram.franxit.data.ShopCheck.isElsewhere("https://www.galaxus.be/fr/s1/product/sony-ratchet-clank-rift-apart-ps5-en-jeu-video-30634104", wanted))
        assertFalse(Matching.isSameProduct("Ratchet & Clank Rift Apart PS4", wanted))
        // The same platform written otherwise, or a title that names none: fine.
        assertFalse(Matching.otherPlatform("Ratchet & Clank: Rift Apart (PlayStation 5)", wanted))
        assertFalse(Matching.otherPlatform("Ratchet & Clank Rift Apart PS4 & PS5", wanted))
        assertFalse(Matching.otherPlatform("Ratchet & Clank Rift Apart", wanted))
        assertFalse(Matching.otherPlatform("Sony PlayStation 5 Pro Digital Edition", "PlayStation 5 Pro"))
        // Switch and Switch 2, Xbox One and Series.
        assertTrue(Matching.otherPlatform("Mario Kart 8 Deluxe - Nintendo Switch", "Mario Kart World Nintendo Switch 2"))
        assertFalse(Matching.otherPlatform("Nintendo Switch 2", "Nintendo Switch 2 console"))
        assertTrue(Matching.otherPlatform("FIFA 23 Xbox One", "FIFA 23 Xbox Series X"))
    }
}
