package com.bartschram.franxit.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AffiliateTest {

    private val codes = "Referrer=ADVNLPPceeb9100f7aa21070065bba51d681563957&utm_source=1563957&utm_medium=Affiliates&utm_campaign=CPS&utm_content=txl"

    @Test
    fun aBolPageGetsFranxitsCodes() {
        assertEquals(
            "https://www.bol.com/be/nl/p/sony-wh-ch720n/9300000123456789/?$codes",
            Affiliate.tag("https://www.bol.com/be/nl/p/sony-wh-ch720n/9300000123456789/"),
        )
    }

    @Test
    fun itsOwnParametersStayAndOtherCodesAreReplaced() {
        assertEquals(
            "https://www.bol.com/be/nl/p/x/9300000123456789/?bltgh=abc&$codes#reviews",
            Affiliate.tag("https://www.bol.com/be/nl/p/x/9300000123456789/?bltgh=abc&utm_source=other&Referrer=someone#reviews"),
        )
    }

    @Test
    fun otherShopsAreLeftAlone() {
        for (url in listOf(
            "https://www.coolblue.be/nl/product/950001/x.html",
            "https://duckduckgo.com/?q=%5Cx+site%3Abol.com",
            "https://notbol.com/p/1",
            "http://www.bol.com/be/nl/p/x/1/",
            "not a link",
        )) assertEquals(url, Affiliate.tag(url))
    }

    @Test
    fun bolComIsAPartnerUnderEachOfItsNames() {
        for (name in listOf("bol.com", "Bol.", "Bol Plaza", "bol")) assertEquals(name, true, Affiliate.isPartner(name))
        for (name in listOf("Coolblue.be", "MediaMarkt", "Amazon.com.be", "Fnac.be")) assertEquals(name, false, Affiliate.isPartner(name))
    }
}
