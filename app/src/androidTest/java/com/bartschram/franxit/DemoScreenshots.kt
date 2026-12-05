package com.bartschram.franxit

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.bartschram.franxit.data.BuyAdvisor
import com.bartschram.franxit.data.CustomOrder
import com.bartschram.franxit.data.Product
import com.bartschram.franxit.data.Repository
import com.bartschram.franxit.data.Verdict
import com.bartschram.franxit.ui.L10n
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.regex.Pattern

/**
 * Takes the screenshots for the website, with the real app doing real work: it starts empty, pastes vergelijk.be links and
 * searches for popular products like a user would, and tracks them; every price, shop, photo and price history comes from the live shops
 * and services, nothing is invented. Of the products tracked, one per advice stays (Top price, Good price, Normal
 * price, High price, No data), in that order; then the same list is shot in Dutch, French and English, switching the
 * app's language as a user would. Run by the "Site screenshots" workflow.
 */
class DemoScreenshots {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val out = File(context.getExternalFilesDir(null), "shots").apply { mkdirs() }
    private val repo = Repository.get(context)

    /**
     * What is tracked. A vergelijk.be link (pasted, as a user would) comes with its full price history, so its advice is
     * the same as in a user's app; a search for the rest, which usually has no history yet (the No data example).
     * Many, so each advice is among them.
     */
    private val links = listOf(
        // What a user's app showed: Top price, and Normal price.
        "https://www.vergelijk.be/games/sony_computer_entertainment/ratchet_clank_rift_apart_playstation_5_575940733/",
        "https://www.vergelijk.be/printer/canon/selphy_cp1500_-_zwart_661964909/",
        // Good price, High price, or otherwise.
        "https://www.vergelijk.be/gsm/apple/iphone_17_256gb_-_black_1150625829/",
        "https://www.vergelijk.be/consoles/ps/ps5_pro_1007106007_779137855/",
        "https://www.vergelijk.be/tablet_pc/samsung/galaxy_tab_s10_lite_128gb_wifi_gray_1138777595/",
        "https://www.vergelijk.be/hoofdtelefoon/sony/draadloze_koptelefoon_met_noise_cancelling_wh-1000xm6_zwart_1098767819/",
    )

    /** (what the user types, a pattern the right result's title must match). */
    private val searches = listOf(
        "AirPods Pro 3" to ".*airpods pro 3.*",
        "Nintendo Switch 2" to ".*switch 2.*",
        "Dyson V15 Detect" to ".*v15.*",
    )

    /** The advices, in the order the Overview shows them. */
    private val verdicts = listOf(Verdict.BUY_NOW, Verdict.CONSIDER_BUYING, Verdict.WAIT, Verdict.WAIT_EXPENSIVE, Verdict.INSUFFICIENT_DATA)

    private val languages = listOf(L10n.Choice.DUTCH to "nl", L10n.Choice.FRENCH to "fr", L10n.Choice.ENGLISH to "en")

    private fun track(choice: L10n.Choice) = mapOf(
        L10n.Choice.ENGLISH to "Track a product", L10n.Choice.DUTCH to "Product volgen", L10n.Choice.FRENCH to "Suivre un produit",
    ).getValue(choice)

    private fun gotIt() = listOf("Got it", "Begrepen", "Compris")

    private fun setLanguage(choice: L10n.Choice) = instrumentation.runOnMainSync { L10n.set(context, choice) }

    private fun startEmpty() {
        setLanguage(L10n.Choice.DUTCH)
        // The emulator is new each run, so the app starts without products (its database is open already: not deleted).
        // No update banner and no battery question on a screenshot.
        context.getSharedPreferences("update_check", Context.MODE_PRIVATE).edit()
            .putString("checked", LocalDate.now().toString()).putInt("latest", 0).commit()
        context.getSharedPreferences("battery", Context.MODE_PRIVATE).edit().putLong("asked", System.currentTimeMillis()).commit()
    }

    private fun launch() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 30_000)
        clearDialogs()
    }

    /** A slow emulator can show "isn't responding" boxes and the first-start tips: click them away. */
    private fun clearDialogs() {
        repeat(3) {
            runCatching { if (device.hasObject(By.textContains("isn't responding"))) device.findObject(By.text("Wait"))?.click() }
            gotIt().forEach { label -> runCatching { device.findObject(By.text(label))?.click() } }
            Thread.sleep(500)
        }
    }

    private fun shot(name: String) {
        clearDialogs()
        device.waitForIdle()
        Thread.sleep(1500)
        val bmp = instrumentation.uiAutomation.takeScreenshot()
        File(out, "$name.png").apply { parentFile?.mkdirs() }.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Waits for [selector], clicking away "isn't responding" boxes meanwhile (the emulator is slow). */
    private fun await(selector: BySelector, timeoutMs: Long): UiObject2? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            runCatching { if (device.hasObject(By.textContains("isn't responding"))) device.findObject(By.text("Wait"))?.click() }
            runCatching { device.findObject(selector) }.getOrNull()?.let { return it }
            Thread.sleep(700)
        }
        return null
    }

    /** For when a step fails: what the screen looked like. */
    private fun debug(name: String) {
        val safe = name.replace(Regex("[^A-Za-z0-9-]+"), "_")
        runCatching { shot("debug-$safe") }
        runCatching { device.dumpWindowHierarchy(File(out, "debug-$safe.xml")) }
    }

    private fun scrollDown() =
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 30)

    /** Back to the Overview: back, and if it doesn't get there, the app started again. */
    private fun backToList(choice: L10n.Choice) {
        repeat(3) { if (device.findObject(By.desc(track(choice))) == null) device.pressBack() }
        if (await(By.desc(track(choice)), 20_000) == null) launch()
    }

    private fun products(): List<Product> = runBlocking { repo.reload(); repo.products.value }

    /** Waits (at most 4 minutes) until no product's check changes for 30 seconds. */
    private fun settle() {
        val end = System.currentTimeMillis() + 240_000
        var last = products().map { it.lastChecked }
        var since = System.currentTimeMillis()
        while (System.currentTimeMillis() < end && System.currentTimeMillis() - since < 30_000) {
            Thread.sleep(5000)
            val now = products().map { it.lastChecked }
            if (now != last) { last = now; since = System.currentTimeMillis() }
        }
    }

    /** Waits until a product more than [before] is tracked and checked. */
    private fun awaitChecked(before: Int) {
        val done = System.currentTimeMillis() + 240_000
        while (System.currentTimeMillis() < done) {
            val all = products()
            if (all.size > before && all.last().lastChecked != null) break
            Thread.sleep(3000)
        }
    }

    /** Pastes [link] in the search field and tracks it ("Track this link"); waits for its first check. */
    private fun trackLink(link: String): Boolean {
        val choice = L10n.Choice.DUTCH
        val plus = await(By.desc(track(choice)), 30_000) ?: run { launch(); await(By.desc(track(choice)), 30_000) }
        if (plus == null) { debug("plus-link"); return false }
        plus.click()
        val field = await(By.clazz("android.widget.EditText"), 30_000) ?: run { debug("field-link"); backToList(choice); return false }
        field.text = link
        val row = await(By.text("Deze link volgen"), 30_000) ?: run { debug("link-" + link.takeLast(30)); backToList(choice); return false }
        val before = products().size
        row.click()
        awaitChecked(before)
        backToList(choice)
        return true
    }

    /** Searches [query] and tracks the result whose title matches [pattern]; waits for its first check. */
    private fun searchAndTrack(query: String, pattern: String): Boolean {
        val choice = L10n.Choice.DUTCH
        val plus = await(By.desc(track(choice)), 30_000) ?: run { launch(); await(By.desc(track(choice)), 30_000) }
        if (plus == null) { debug("plus-$pattern"); return false }
        plus.click()
        val field = await(By.clazz("android.widget.EditText"), 30_000) ?: run { debug("field-$pattern"); backToList(choice); return false }
        field.text = query
        device.pressEnter()
        val inTitle = By.text(Pattern.compile(pattern, Pattern.CASE_INSENSITIVE or Pattern.DOTALL))
        val end = System.currentTimeMillis() + 120_000
        var result: UiObject2? = null
        while (result == null && System.currentTimeMillis() < end) {
            result = runCatching { device.findObjects(inTitle).firstOrNull { it.className != "android.widget.EditText" } }.getOrNull()
            if (result == null) Thread.sleep(1000)
        }
        if (result == null) { debug("search-$pattern"); backToList(choice); return false }
        val before = products().size
        result.click()
        awaitChecked(before)
        backToList(choice)
        return true
    }

    @Test
    fun takeScreenshots() {
        out.deleteRecursively()
        out.mkdirs()
        startEmpty()
        launch()

        links.forEach { runCatching { trackLink(it) } }
        searches.forEach { (query, pattern) -> runCatching { searchAndTrack(query, pattern) } }

        // One product per advice, in the advices' order; the others removed.
        val tracked = products()
        val advice = tracked.associateWith { BuyAdvisor.advise(it).verdict }
        // Preferably one whose last check went fine: one that failed is checked again each time the app opens, so
        // its price could differ between the languages' screenshots.
        val kept = verdicts.mapNotNull { v ->
            tracked.firstOrNull { advice[it] == v && it.lastError == null } ?: tracked.firstOrNull { advice[it] == v }
        }
        File(out, "advice.txt").writeText(tracked.joinToString("\n") { "${advice[it]} · ${it.displayName} · ${it.latest?.price} · ${it.lastError ?: "ok"}" })
        runBlocking { (tracked - kept.toSet()).forEach { repo.delete(it.id) } }
        // The Overview in that order (the app's own order: My order).
        context.getSharedPreferences("app", Context.MODE_PRIVATE).edit()
            .putString("sort", "CUSTOM").putString("custom_order", CustomOrder.encode(kept.map { it.id })).commit()
        // The advice and details screenshots: the best advice that has a price history.
        val shown = kept.firstOrNull { advice[it] != Verdict.INSUFFICIENT_DATA }
        // The app opened once and left to finish what it checks on opening, so every language shows the same prices.
        launch()
        settle()

        languages.forEach { (choice, code) ->
            setLanguage(choice)
            launch()
            await(By.desc(track(choice)), 30_000)
            Thread.sleep(8_000) // the photos
            shot("$code/2-overview")
            if (shown != null) {
                val name = shown.displayName
                (await(By.text(name), 20_000) ?: await(By.textContains(name.take(20)), 10_000))?.click()
                Thread.sleep(6_000)
                shot("$code/3-advice")
                scrollDown()
                scrollDown()
                shot("$code/4-details")
                backToList(choice)
            }
        }
        check(kept.size >= 4) { "Only ${kept.size} kinds of advice among ${tracked.size} products" }
    }
}
