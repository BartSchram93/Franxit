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
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.regex.Pattern

/**
 * Takes the screenshots for the website, with the real app doing real work: it starts empty, searches for popular
 * products like a user would, and tracks them. Every price, shop, photo and price history on the screenshots comes
 * from the live shops and services. Nothing is invented and nothing is seeded. Run by the "Site screenshots" workflow,
 * one language per run.
 */
class DemoScreenshots {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val out = File(context.getExternalFilesDir(null), "shots").apply { mkdirs() }

    /** (what the user types, a pattern the right result's title must match) */
    private val products = listOf(
        "iPhone 17 256GB" to ".*iphone 17.*",
        "AirPods Pro 3" to ".*airpods pro 3.*",
        "PlayStation 5 Pro" to ".*playstation 5 pro.*",
        "Samsung Galaxy S25" to ".*galaxy s25.*",
        "Sony WH-1000XM5" to ".*wh-?1000xm5.*",
        "Nintendo Switch 2" to ".*switch 2.*",
        "Dyson V15 Detect" to ".*v15.*",
        "Philips Airfryer XXL" to ".*airfryer.*",
    )

    // One language per run ("ENGLISH", "DUTCH" or "FRENCH"): the app is set to it, and these are the words it shows.
    private val language = InstrumentationRegistry.getArguments().getString("lang") ?: "DUTCH"
    private val TRACK = mapOf("ENGLISH" to "Track a product", "DUTCH" to "Product volgen", "FRENCH" to "Suivre un produit").getValue(language)
    private val TYPICAL = mapOf("ENGLISH" to "Typical", "DUTCH" to "Gebruikelijk", "FRENCH" to "Habituel").getValue(language)
    /** The best advice ("Top price"): its product gives the advice screenshots, when one has it. */
    private val TOP = mapOf("ENGLISH" to "Top price", "DUTCH" to "Topprijs", "FRENCH" to "Top prix").getValue(language)
    private val GOT_IT = mapOf("ENGLISH" to "Got it", "DUTCH" to "Begrepen", "FRENCH" to "Compris").getValue(language)

    private fun startEmpty() {
        context.getSharedPreferences("language", Context.MODE_PRIVATE).edit().putString("choice", language).commit()
        // The emulator is new each run, so the app starts without products (its database is open already: not deleted).
        // No update banner while taking screenshots.
        context.getSharedPreferences("update_check", Context.MODE_PRIVATE).edit()
            .putString("checked", LocalDate.now().toString()).putInt("latest", 0).commit()
        // No battery question: it isn't asked on a new phone anyway, but never on a screenshot.
        context.getSharedPreferences("battery", Context.MODE_PRIVATE).edit().putLong("asked", System.currentTimeMillis()).commit()
    }

    /** A slow emulator can show "isn't responding" boxes and the first-start tips: click them away. */
    private fun clearDialogs() {
        repeat(3) {
            runCatching { if (device.hasObject(By.textContains("isn't responding"))) device.findObject(By.text("Wait"))?.click() }
            runCatching { device.findObject(By.text(GOT_IT))?.click() }
            Thread.sleep(500)
        }
    }

    private fun shot(name: String) {
        clearDialogs()
        device.waitForIdle()
        Thread.sleep(1500)
        val bmp = instrumentation.uiAutomation.takeScreenshot()
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
        // A file name the upload takes: letters and digits only (a pattern's ".*" isn't).
        val safe = name.replace(Regex("[^A-Za-z0-9-]+"), "_")
        runCatching { shot("debug-$safe") }
        runCatching { device.dumpWindowHierarchy(File(out, "debug-$safe.xml")) }
    }

    private fun scrollDown() =
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 30)

    private fun scrollUp() =
        device.swipe(device.displayWidth / 2, device.displayHeight / 4, device.displayWidth / 2, device.displayHeight * 3 / 4, 30)

    /**
     * Whether the product just opened has a price history (its advice and chart show): "Typical" under the chart, at
     * the bottom of the page, out of view until scrolled to. Looked for while its first check runs, then back on top.
     */
    private fun hasHistory(): Boolean {
        // A new product's first check, with its history from the comparison site: a few minutes on a slow emulator.
        val end = System.currentTimeMillis() + 240_000
        var found = false
        while (!found && System.currentTimeMillis() < end) {
            Thread.sleep(8_000)
            repeat(3) { scrollDown() }
            found = runCatching { device.hasObject(By.textContains(TYPICAL)) }.getOrDefault(false)
            repeat(4) { scrollUp() }
        }
        return found
    }

    private fun backToList() {
        repeat(3) { if (device.findObject(By.desc(TRACK)) == null) device.pressBack() }
        await(By.desc(TRACK), 60_000)
    }

    @Test
    fun takeScreenshots() {
        out.listFiles()?.forEach { it.delete() }
        startEmpty()

        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 30_000)
        clearDialogs()

        var tracked = 0
        var withAdvice = false
        var topAdvice = false
        products.forEach { (query, word) ->
            // Search like a user: tap +, type, press Enter, wait for the results (each shown once its page is read).
            (await(By.desc(TRACK), 60_000) ?: run { debug("plus-$word"); error("No + button") }).click()
            val field = await(By.clazz("android.widget.EditText"), 60_000) ?: run { debug("field-$word"); error("No search field") }
            field.text = query
            device.pressEnter()
            val inTitle = By.text(Pattern.compile(word, Pattern.CASE_INSENSITIVE or Pattern.DOTALL))
            val end = System.currentTimeMillis() + 120_000
            var result: UiObject2? = null
            while (result == null && System.currentTimeMillis() < end) {
                result = runCatching { device.findObjects(inTitle).firstOrNull { it.className != "android.widget.EditText" } }.getOrNull()
                if (result == null) Thread.sleep(1000)
            }
            if (result == null) {
                // Not found: leave it out (never invent it) and go on with the next product.
                debug("search-$word")
                backToList()
                return@forEach
            }
            tracked++
            if (tracked == 1) {
                Thread.sleep(8_000) // more results and their photos
                device.pressBack() // the keyboard down: the results in view
                Thread.sleep(1_000)
                shot("1-search")
                result = device.findObjects(inTitle).firstOrNull { it.className != "android.widget.EditText" } ?: result
            }
            // Tap the result: the app tracks it and opens it. The advice and chart need a price history (the
            // comparison site's): the first product that has one gives the advice and details screenshots.
            result.click()
            val history = hasHistory()
            // The first product with an advice, replaced by one with the best advice ("Top price") when one comes.
            val top = history && runCatching { device.hasObject(By.text(TOP)) }.getOrDefault(false)
            if (history && (!withAdvice || (top && !topAdvice))) {
                withAdvice = true
                topAdvice = top
                shot("3-advice")
                scrollDown()
                scrollDown()
                shot("4-details")
            }
            backToList()
        }
        Thread.sleep(10_000) // the last photos are still coming in
        shot("2-overview")
        check(tracked >= 5) { "Only $tracked products could be tracked" }
        check(withAdvice) { "No product with a price history for the advice" }
    }
}
