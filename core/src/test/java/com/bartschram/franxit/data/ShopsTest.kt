package com.bartschram.franxit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShopsTest {

    @Test
    fun telecomOperatorsAreNoShopsToCompare() {
        // Their phones' prices go with a subscription (Telenet's iPhone 17 at € 779 "with internet").
        for (op in listOf("Telenet", "www2.telenet.be", "Proximus", "BASE", "Orange Belgium", "Scarlet", "Mobile Vikings", "KPN", "vodafone.nl", "Telecom.mediamarkt.be", "Telenetshop.auva.be", "proximusshop.be"))
            assertTrue(op, Shops.isTelecomOperator(op))
        for (shop in listOf("Coolblue.be", "Bol.com", "123telecomshop.nl", "Gomibo.be", "Dutch Plaza", "Basecamp Outdoor", "Digitec"))
            assertTrue(shop, !Shops.isTelecomOperator(shop))
        val combined = ShopPrices.combine(
            listOf(ShopOffer("Telenet", 779.0, true)),
            listOf(ShopOffer("Bol.com", 949.0, true), ShopOffer("Proximus", 499.0, true)),
            listOf(ShopOffer("Coolblue.be", 1079.0, null)),
            googleProduct = false,
        )
        assertEquals(listOf("Bol.com", "Coolblue.be"), combined.map { it.seller }.sorted())
    }

    @Test
    fun conradElectronicIsConradBe() {
        // Google Shopping's "Conrad Electronic" links to conrad.nl, at business prices without VAT (€ 64,45 for
        // € 77,99): the same shop as Conrad.be, read at its Belgian site.
        assertEquals("Conrad.be", Shops.name("Conrad Electronic"))
        assertTrue(TrustedShops.same("Conrad Electronic", "Conrad.be"))
        assertEquals("conrad.be", com.bartschram.franxit.scrape.GoogleShopping.siteOf("Conrad Electronic"))
    }

    @Test
    fun namesShopsByTheirWebsite() {
        assertEquals("Bol.com", Shops.name("Bol."))
        assertEquals("Bol.com", Shops.name("Bol Plaza"))
        assertEquals("Bol.com partner", Shops.name("Bol Plaza", partners = true))
        assertEquals("Fnac.be", Shops.name("Fnac Marketplace"))
        assertEquals("Cameranu.be", Shops.name("Cameranu"))
        assertEquals("Amazon.com.be", Shops.name("Amazon"))
        assertEquals("MediaMarkt.be", Shops.name("MediaMarkt"))
    }

    @Test
    fun keepsWebsitesWithACapital() {
        assertEquals("Coolblue.be", Shops.name("coolblue.be"))
        assertEquals("Coolblue.be", Shops.name("www.coolblue.be"))
        assertEquals("Techinn.com", Shops.name("Techinn.com"))
        assertEquals("VandenBorre.be", Shops.name("VandenBorre.be"))
    }

    @Test
    fun leavesUnknownNamesAlone() {
        assertEquals("Some Shop", Shops.name("Some Shop"))
    }

    @Test
    fun ignoresAccents() {
        assertEquals("Krefel.be", Shops.name("Krëfel"))
    }

    @Test
    fun aShopInSmallLettersGetsACapital() {
        assertEquals("Nintendo", Shops.name("nintendo"))
        assertEquals("eBay", Shops.name("eBay"))
    }

    @Test
    fun amazonBeIsAmazonComBe() {
        assertEquals("Amazon.com.be", Shops.name("Amazon.be"))
        assertEquals("Amazon.com.be", Shops.name("amazon.be"))
        assertTrue(TrustedShops.same("Amazon.be", "Amazon.com.be"))
    }

    @Test
    fun aShopsDutchSiteIsItsBelgianOneWhenItHasOne() {
        // vergelijk.be lists Dyson.be and VandenBorre.be: their Dutch names are shown and read as those.
        assertEquals("Dyson.be", Shops.name("Dyson.nl"))
        assertEquals("dyson.be", com.bartschram.franxit.scrape.GoogleShopping.siteOf("Dyson.nl"))
        assertEquals("coolblue.be", com.bartschram.franxit.scrape.GoogleShopping.siteOf("Coolblue.nl"))
        assertEquals("Coolblue.be", Shops.name("Coolblue.nl"))
        // A Dutch shop without a Belgian site stays Dutch.
        assertEquals("Kabelshop.nl", Shops.name("Kabelshop.nl"))
        assertEquals("kabelshop.nl", com.bartschram.franxit.scrape.GoogleShopping.siteOf("Kabelshop.nl"))
    }
}
