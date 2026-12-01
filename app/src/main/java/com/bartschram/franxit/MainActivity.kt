package com.bartschram.franxit

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.LifecycleOwner
import androidx.compose.runtime.DisposableEffect
import android.provider.Settings
import android.app.Activity
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.bartschram.franxit.data.Discounts
import com.bartschram.franxit.data.Photos
import com.bartschram.franxit.data.Repository
import com.bartschram.franxit.data.ShareLink
import com.bartschram.franxit.ui.L10n
import com.bartschram.franxit.ui.LanguageDialog
import com.bartschram.franxit.ui.t
import com.bartschram.franxit.ui.tMessage
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.bartschram.franxit.data.Analytics
import com.bartschram.franxit.ui.mergeSameShop
import com.bartschram.franxit.scrape.GoogleShopping
import com.bartschram.franxit.data.ShoppingSettings
import com.bartschram.franxit.data.Shops
import com.bartschram.franxit.ui.DetailScreen
import com.bartschram.franxit.ui.ListScreen
import com.bartschram.franxit.ui.SearchScreen
import com.bartschram.franxit.ui.DiscountsDialog
import com.bartschram.franxit.ui.SortOrder
import com.bartschram.franxit.ui.checkedLabel
import com.bartschram.franxit.ui.theme.FranxitTheme
import androidx.glance.appwidget.updateAll
import com.bartschram.franxit.widget.PriceListWidget
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val sharedUrl = mutableStateOf<String?>(null)
    // A product a friend shared (from its link): the app asks whether to track it.
    private val sharedProduct = mutableStateOf<ShareLink.Shared?>(null)
    private val openProductId = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        L10n.init(applicationContext)
        // key(): when the language changes, everything is drawn again in the new one.
        setContent { FranxitTheme { androidx.compose.runtime.key(L10n.choice) { App(sharedUrl, openProductId, sharedProduct) } } }
    }

    override fun onStart() {
        super.onStart()
        // Earlier versions kept a small "usage" file for an anonymous daily count; it is gone for good.
        applicationContext.deleteSharedPreferences("usage")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        if (intent.action == Intent.ACTION_SEND) {
            sharedUrl.value = intent.getStringExtra(Intent.EXTRA_TEXT)?.let { URL_REGEX.find(it)?.value }
        }
        // A link from a friend's shared advice: ask whether to track that product.
        if (intent.action == Intent.ACTION_VIEW) ShareLink.parse(intent.dataString)?.let { sharedProduct.value = it }
        intent.getLongExtra(EXTRA_PRODUCT_ID, -1).takeIf { it >= 0 }?.let { openProductId.value = it }
    }

    companion object {
        const val EXTRA_PRODUCT_ID = "product_id"
        private val URL_REGEX = Regex("""https?://\S+""")
    }
}

@Composable
private fun App(sharedUrl: MutableState<String?>, openProductId: MutableState<Long?>, sharedProduct: MutableState<ShareLink.Shared?>) {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    val allProducts by repo.products.collectAsState()
    val removing by repo.removing.collectAsState()
    // Products swiped away are hidden while their Undo time runs.
    val products = remember(allProducts, removing) { allProducts.filter { it.id !in removing } }
    val progress by repo.progress.collectAsState()
    // "Refresh all", running as background work: shown as refreshing while it runs, and how it went once it's done.
    val refreshWork by remember {
        androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(com.bartschram.franxit.work.RefreshWorker.NAME)
    }.collectAsState(initial = null)
    val refreshingAll = refreshWork.orEmpty().any { !it.state.isFinished }
    // The refreshes already reported (or done before the app opened): each one's result is said once.
    var reportedRefreshes by remember { mutableStateOf<Set<java.util.UUID>?>(null) }
    LaunchedEffect(refreshWork) {
        val work = refreshWork ?: return@LaunchedEffect
        val done = work.filter { it.state == androidx.work.WorkInfo.State.SUCCEEDED }
        reportedRefreshes?.let { reported ->
            done.filter { it.id !in reported }.forEach { info ->
                val failed = info.outputData.getInt(com.bartschram.franxit.work.RefreshWorker.FAILED, 0)
                if (failed == 1) Toast.makeText(context, t("1 product couldn't be checked"), Toast.LENGTH_LONG).show()
                else if (failed > 1) Toast.makeText(context, t("%d products couldn't be checked", failed), Toast.LENGTH_LONG).show()
            }
        }
        reportedRefreshes = (reportedRefreshes ?: emptySet()) + done.map { it.id }
    }
    val confirmed by repo.confirmed.collectAsState()
    val found by repo.found.collectAsState()
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    // A link shared from the browser opens the search with it, to find it on vergelijk.be.
    var searchStart by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("app", Context.MODE_PRIVATE) }
    var sort by remember {
        mutableStateOf(runCatching { SortOrder.valueOf(prefs.getString("sort", null)!!) }.getOrDefault(SortOrder.ADDED))
    }
    // Your own order of the products (SortOrder.CUSTOM), dragged on the Overview.
    var customOrder by remember { mutableStateOf(com.bartschram.franxit.data.CustomOrder.decode(prefs.getString("custom_order", null))) }
    var photoVersion by remember { mutableStateOf(0) }
    var showTips by remember { mutableStateOf(!prefs.getBoolean("tips_seen", false)) }
    var alertsOnly by remember { mutableStateOf(prefs.getBoolean("alerts_only", false)) }
    var discounts by remember { mutableStateOf(Discounts.load(context)) }
    var showDiscounts by rememberSaveable { mutableStateOf(false) }
    var showLanguage by rememberSaveable { mutableStateOf(false) }
    // After setting a price alert, while Android limits Franxit in the background: ask to lift it (see Battery).
    var askBattery by rememberSaveable { mutableStateOf(false) }
    val shoppingKey = remember { ShoppingSettings.enabled() }
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun notificationsAllowed() = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    var notificationsOn by remember { mutableStateOf(notificationsAllowed()) }
    // Checked again whenever the app comes back, e.g. from Android's notification settings.
    // The activity itself; the old LocalLifecycleOwner from compose-ui is deprecated.
    var returned by remember { mutableStateOf(0) }
    val lifecycle = (context as LifecycleOwner).lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsOn = notificationsAllowed()
                // You use the app (opened, or back to it, from a price alert too): the scheduled checks go by it. Back
                // after a month or more, when they were spaced or paused: what went stale is refreshed now.
                if (com.bartschram.franxit.data.Activity.markActive(context) != com.bartschram.franxit.data.UpdatePolicy.Frequency.DAILY) returned++
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsOn = notificationsAllowed()
    }
    val appPrefs = remember { context.getSharedPreferences("app", Context.MODE_PRIVATE) }
    fun requestNotifications() {
        appPrefs.edit { putBoolean("asked_notifications", true) }
        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /**
     * Android shows its permission question only so often; after that, the app's notification
     * settings are the way to turn them on.
     */
    fun turnOnNotifications() {
        val activity = context as? Activity
        val canAsk = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            (!appPrefs.getBoolean("asked_notifications", false) ||
                activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true)
        if (canAsk) {
            requestNotifications()
        } else {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }
    }

    // An alert is pointless if Android blocks the app's notifications.
    fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestNotifications()
    }
    val limitMessage = t("You're following the maximum of %d products. Remove one to add another.", Repository.MAX_PRODUCTS)
    fun add(url: String, via: String, title: String? = null) {
        scope.launch {
            if (!repo.canAdd()) {
                toast(limitMessage)
                return@launch
            }
            Analytics.track("product_added", mapOf("via" to via))
            refreshing = true
            // The product opens at once, with its searching words; vergelijk.be's shops come in first,
            // Google Shopping's after.
            try {
                // Only opened from the callback: if you went back to the list meanwhile, it stays there.
                repo.add(url.trim(), title) { id -> scope.launch { selectedId = id } }
            } finally {
                refreshing = false
            }
        }
    }

    LaunchedEffect(Unit) {
        repo.reload()
        // The first time the app is opened in a day: the products the night didn't check (the phone's network
        // asleep, a check that failed) are checked now, by themselves.
        val today = java.time.LocalDate.now().toString()
        if (prefs.getString("missed_checked_day", null) != today) {
            prefs.edit { putString("missed_checked_day", today) }
            scope.launch {
                refreshing = true
                try {
                    repo.checkMissed()
                } finally {
                    refreshing = false
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33 && !notificationsOn) requestNotifications()
    }
    LaunchedEffect(returned) {
        if (returned == 0) return@LaunchedEffect
        scope.launch {
            refreshing = true
            try {
                repo.checkMissed()
            } finally {
                refreshing = false
            }
        }
    }
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(sharedUrl.value) {
        sharedUrl.value?.let { searchStart = it; searching = true; sharedUrl.value = null }
    }
    LaunchedEffect(openProductId.value) {
        openProductId.value?.let { selectedId = it; openProductId.value = null }
    }

    val selected = products.firstOrNull { it.id == selectedId }
    if (searching) {
        BackHandler { searching = false }
        SearchScreen(
            search = { repo.search(it) },
            discover = { repo.discover(it) },
            suggest = { repo.suggest(it) },
            photoOf = { repo.photoOf(it) },
            titleFromLink = { repo.productTitleFor(it) },
            onPick = { url, title -> searching = false; searchStart = ""; add(url, "search", title) },
            onBack = { searching = false; searchStart = "" },
            initialQuery = searchStart,
        )
    } else if (selected != null) {
        BackHandler { selectedId = null }
        // The Buy button's page looked up while you look at the product, so a tap opens it at once.
        LaunchedEffect(selected.id) { repo.prepareShopLinks(selected) }
        DetailScreen(
            product = selected,
            refreshing = refreshing,
            onBack = { selectedId = null },
            onRefresh = {
                scope.launch {
                    refreshing = true
                    repo.checkOne(selected.id).onFailure { toast(tMessage(it.message.orEmpty())) }
                    refreshing = false
                }
            },
            onDelete = {
                selectedId = null
                scope.launch { repo.delete(selected.id) }
            },
            onRename = { name -> scope.launch { repo.rename(selected.id, name) } },
            photoChoice = remember(selected.id, photoVersion) { Photos.choice(context, selected.id) },
            // A Google Shopping product already shows Google's photo; for others, once a search found one.
            googlePhoto = remember(selected.id, photoVersion, selected.lastChecked) {
                GoogleShopping.queryOf(selected.url) == null && Photos.googlePhoto(context, selected.id) != null
            },
            photoVersion = photoVersion,
            onPhoto = { choice ->
                scope.launch {
                    repo.setPhoto(selected.id, choice)
                    photoVersion++
                }
            },
            onSetTarget = { price ->
                if (price != null) Analytics.track("price_alert_set")
                scope.launch { repo.setTarget(selected.id, price) }
                if (price != null && com.bartschram.franxit.data.Battery.shouldAsk(context)) askBattery = true
            },
            onSetNotify = { on ->
                scope.launch { repo.setNotify(selected.id, on) }
                if (on) askForNotifications()
            },
            discounts = discounts,
            shopLink = { seller -> repo.shopLink(selected, seller) },
            shopStatus = { seller -> com.bartschram.franxit.data.ShoppingSettings.shopStatus(context, selected.id, seller) },
            shopNote = { seller -> com.bartschram.franxit.data.ShoppingSettings.shopNote(context, selected.id, seller) },
            googleAuto = shoppingKey && GoogleShopping.queryOf(selected.url) == null &&
                mergeSameShop(selected.offers).size <= 3,
            confirmed = confirmed[selected.id],
            found = found[selected.id],
            checkSteps = { com.bartschram.franxit.data.ShoppingSettings.checkSteps(context, selected.id) },
            leftOut = { com.bartschram.franxit.data.ShoppingSettings.leftOut(context, selected.id) },
        )
    } else {
        ListScreen(
            products = products,
            refreshing = refreshing || refreshingAll,
            progress = progress,
            // Android's own background work: it goes on when you leave the app (see RefreshWorker).
            onRefresh = { com.bartschram.franxit.work.RefreshWorker.start(context) },
            onOpen = { selectedId = it.id },
            // At the limit: said before a search is spent.
            onAdd = { scope.launch { if (repo.canAdd()) searching = true else toast(limitMessage) } },
            sort = sort,
            onSort = {
                sort = it
                prefs.edit { putString("sort", it.name) }
                // The home-screen widget uses the same sorting.
                scope.launch { runCatching { PriceListWidget().updateAll(context) } }
            },
            alertsOnly = alertsOnly,
            customOrder = customOrder,
            onReorder = {
                customOrder = it
                prefs.edit { putString("custom_order", com.bartschram.franxit.data.CustomOrder.encode(it)) }
                scope.launch { runCatching { PriceListWidget().updateAll(context) } }
            },
            onAlertsOnly = {
                alertsOnly = it
                prefs.edit { putBoolean("alerts_only", it) }
                // The home-screen widget follows the same filter.
                scope.launch { runCatching { PriceListWidget().updateAll(context) } }
            },
            onSetAlert = { product, price ->
                if (price != null) Analytics.track("price_alert_set")
                scope.launch {
                    repo.setTarget(product.id, price)
                    // Alerts muted with the old "Notify me" switch notify again once saved.
                    if (price != null && !product.notify) repo.setNotify(product.id, true)
                }
                if (price != null) askForNotifications()
                if (price != null && com.bartschram.franxit.data.Battery.shouldAsk(context)) askBattery = true
            },
            discounts = discounts,
            onDiscounts = { showDiscounts = true },
            onLanguage = { showLanguage = true },
            notificationsOn = notificationsOn,
            onTurnOnNotifications = { turnOnNotifications() },
            // Why prices weren't checked at night, from the last nightly round (NightLog).
            staleReason = remember(products, notificationsOn) { nightReason(context) },
            onBattery = if (remember(products, notificationsOn) { com.bartschram.franxit.data.Battery.unrestricted(context) }) null
                else ({ com.bartschram.franxit.data.Battery.openSettings(context) }),
            showTips = showTips,
            photoVersion = photoVersion,
            onTipsSeen = { showTips = false; prefs.edit { putBoolean("tips_seen", true) } },
            onShowTips = { showTips = true },
            onDelete = { product -> repo.deleteAfterUndoTime(product.id) },
            onUndoDelete = { product -> repo.undoDelete(product.id) },
        )
    }

    sharedProduct.value?.let { shared ->
        // A preview of the shared product (photo, name, price) before you track it.
        com.bartschram.franxit.ui.SharedProductDialog(
            shared = shared,
            preview = { repo.preview(it) },
            onTrack = { name -> sharedProduct.value = null; add(shared.url, "shared_link", name) },
            onDismiss = { sharedProduct.value = null },
        )
    }

    if (askBattery) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askBattery = false; com.bartschram.franxit.data.Battery.asked(context) },
            title = { androidx.compose.material3.Text(t("Price alerts without opening the app")) },
            text = {
                androidx.compose.material3.Text(
                    t("Android limits apps you don't open every day. Set Franxit's battery to \"Unrestricted\", so prices are checked every day and you're told when a price drops, even when you don't open the app."),
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    askBattery = false
                    com.bartschram.franxit.data.Battery.asked(context)
                    com.bartschram.franxit.data.Battery.openSettings(context)
                }) { androidx.compose.material3.Text(t("Settings")) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { askBattery = false; com.bartschram.franxit.data.Battery.asked(context) }) {
                    androidx.compose.material3.Text(t("Later"))
                }
            },
        )
    }

    if (showLanguage) {
        LanguageDialog(
            choice = L10n.choice,
            onChoose = { choice ->
                L10n.set(context, choice)
                // The home-screen widget speaks the same language.
                scope.launch { runCatching { PriceListWidget().updateAll(context) } }
            },
            onDismiss = { showLanguage = false },
        )
    }

    if (showDiscounts) {
        DiscountsDialog(
            discounts = discounts,
            shops = products.flatMap { p -> p.offers.map { it.seller } }.filter { it.isNotBlank() }
                // One entry per shop: a discount for bol.com also counts for its partners.
                .distinctBy { Shops.name(it) }.sortedBy { Shops.name(it).lowercase() },
            onSet = { shop, percent ->
                Discounts.set(context, shop, percent)
                discounts = Discounts.load(context)
                // The widget shows your discounted price too.
                scope.launch { runCatching { PriceListWidget().updateAll(context) } }
            },
            onDismiss = { showDiscounts = false },
        )
    }
}

/**
 * Why prices weren't checked at night, from the last nightly round: Android didn't start it (its battery limits), or
 * there was no internet. Null when it can't be told (the general warning is shown then).
 */
private fun nightReason(context: Context): String? {
    val round = com.bartschram.franxit.work.NightLog.last(context)
    val dayAgo = System.currentTimeMillis() - 30L * 60 * 60 * 1000
    return when {
        round == null || round.started < dayAgo -> t("Android didn't start the nightly check")
        round.noConnection > 0 -> t("No internet during the nightly check")
        else -> null
    }
}
