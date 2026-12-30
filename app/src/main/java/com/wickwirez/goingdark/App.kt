package com.wickwirez.goingdark

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@Composable
fun GoingDarkApp() {
    val ctx = LocalContext.current
    val brokers = remember { loadBrokers(ctx) }
    val scanList = remember { brokers.filter { it.search.isNotEmpty() && !it.hand } }
    val results = remember {
        mutableStateMapOf<String, BrokerResult>().apply { putAll(Store.loadResults(ctx)) }
    }
    val sent = remember {
        mutableStateMapOf<String, Long>().apply { putAll(Store.loadSent(ctx)) }
    }
    var profile by remember { mutableStateOf(Store.loadProfile(ctx)) }
    var screen by remember { mutableStateOf(if (profile.ready) Screen.HOME else Screen.PROFILE) }
    var target by remember { mutableStateOf<Broker?>(null) }
    var targetUrl by remember { mutableStateOf("") }
    var todoOnly by remember { mutableStateOf(false) }
    var overdueOnly by remember { mutableStateOf(false) }
    // True while START NEXT UNSENT is walking through the opt-outs you have not sent yet.
    var chain by remember { mutableStateOf(false) }
    // Ids you tapped SKIP FOR NOW on during this run of START NEXT UNSENT.
    var skipped by remember { mutableStateOf(listOf<String>()) }
    val listState = rememberLazyListState()
    // What is in the search box, and where its results are scrolled to. Kept here so both are still there when
    // you come back from an opt-out page.
    var query by rememberSaveable { mutableStateOf("") }
    val searchState = rememberLazyListState()

    val save: () -> Unit = { Store.saveSent(ctx, sent.toMap()) }
    val touch: () -> Unit = {
        timerTouch(sent, System.currentTimeMillis())
        save()
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cyan, onPrimary = Bg, secondary = Pink, background = Bg, onBackground = Ink,
            surface = Panel, onSurface = Ink, onSurfaceVariant = Dim, outline = Dim
        )
    ) {
        Box(Modifier.fillMaxSize().background(Bg).safeDrawingPadding()) {
            val t = target
            when {
                screen == Screen.OPTOUT && t != null -> key(t.id) {
                    OptOutScreen(
                        t, profile, targetUrl,
                        onSent = {
                            markSent(sent, t.id, System.currentTimeMillis())
                            touch()
                            val n = if (chain) nextUnsent(brokers, sent, skipped) else null
                            if (n != null) {
                                target = n
                                targetUrl = ""
                            } else {
                                chain = false
                                screen = Screen.HOME
                            }
                        },
                        onNone = {
                            sent[noneKey(t.id)] = System.currentTimeMillis()
                            touch()
                            val n = if (chain) nextUnsent(brokers, sent, skipped) else null
                            if (n != null) {
                                target = n
                                targetUrl = ""
                            } else {
                                chain = false
                                screen = Screen.HOME
                            }
                        },
                        onExit = {
                            chain = false
                            screen = Screen.HOME
                        },
                        onSkip = if (chain) {
                            {
                                val sk = skipped + t.id
                                skipped = sk
                                val n = nextUnsent(brokers, sent, sk)
                                if (n != null) {
                                    target = n
                                    targetUrl = ""
                                } else {
                                    chain = false
                                    screen = Screen.HOME
                                }
                            }
                        } else null
                    )
                }
                screen == Screen.PROFILE -> ProfileScreen(
                    profile,
                    canGoBack = profile.ready,
                    onBack = { screen = Screen.HOME },
                    onSave = { p ->
                        profile = p
                        Store.saveProfile(ctx, p)
                        screen = Screen.HOME
                    },
                    backup = {
                        BackupPanel(
                            profile, results.toMap(), sent.toMap(),
                            onRestore = { r ->
                                profile = r.profile
                                Store.saveProfile(ctx, r.profile)
                                results.clear()
                                results.putAll(r.results)
                                Store.saveResults(ctx, results.values.toList())
                                sent.clear()
                                sent.putAll(r.sent)
                                Store.saveSent(ctx, sent.toMap())
                                screen = if (r.profile.ready) Screen.HOME else Screen.PROFILE
                            }
                        )
                    }
                )
                screen == Screen.SCAN -> ScanScreen(
                    scanList, profile,
                    onResult = { r ->
                        results[r.brokerId] = r
                        Store.saveResults(ctx, results.values.toList())
                        if (applyScan(sent, r.brokerId, r.status, r.checkedAt)) save()
                    },
                    onExit = { screen = Screen.HOME }
                )
                screen == Screen.HELP -> HelpScreen(
                    onBack = { screen = Screen.HOME },
                    onOpen = { url -> openUrl(ctx, url) }
                )
                else -> HomeScreen(
                    brokers, results, sent, profile, listState,
                    todoOnly = todoOnly,
                    onTodoToggle = { todoOnly = !todoOnly; overdueOnly = false },
                    overdueOnly = overdueOnly,
                    onOverdueToggle = { overdueOnly = !overdueOnly; todoOnly = false },
                    query = query,
                    onQuery = { query = it },
                    searchState = searchState,
                    onScan = { screen = Screen.SCAN },
                    onProfile = { screen = Screen.PROFILE },
                    onHelp = { screen = Screen.HELP },
                    onFinalSent = { b ->
                        sent[finalKey(b.id)] = System.currentTimeMillis()
                        save()
                    },
                    onStartNext = {
                        var n = nextUnsent(brokers, sent, skipped)
                        if (n == null) {
                            skipped = emptyList()
                            n = nextUnsent(brokers, sent)
                        }
                        if (n != null) {
                            chain = true
                            touch()
                            target = n
                            targetUrl = ""
                            screen = Screen.OPTOUT
                        }
                    },
                    onOptOut = { b, url ->
                        touch()
                        target = b
                        targetUrl = url
                        screen = Screen.OPTOUT
                    },
                    onExternal = { url ->
                        touch()
                        openUrl(ctx, url)
                    },
                    onMarkSent = { b ->
                        markSent(sent, b.id, System.currentTimeMillis())
                        touch()
                    },
                    onSetManual = { b, on ->
                        if (on) {
                            sent[manualKey(b.id)] = System.currentTimeMillis()
                            forgetDrop(sent, b.id)
                        } else {
                            sent.remove(manualKey(b.id))
                        }
                        save()
                    },
                    onSetNone = { b, on ->
                        if (on) sent[noneKey(b.id)] = System.currentTimeMillis() else sent.remove(noneKey(b.id))
                        save()
                    },
                    onSetRemoved = { b, on ->
                        if (on) sent[removedKey(b.id)] = System.currentTimeMillis() else sent.remove(removedKey(b.id))
                        save()
                    },
                    onSetReported = { b, on ->
                        if (on) sent[reportedKey(b.id)] = System.currentTimeMillis() else sent.remove(reportedKey(b.id))
                        save()
                    },
                    onSetPending = { b, on ->
                        if (on) sent[pendingKey(b.id)] = System.currentTimeMillis() else sent.remove(pendingKey(b.id))
                        save()
                    },
                    onAppeal = { b ->
                        sent[appealKey(b.id)] = System.currentTimeMillis()
                        save()
                    },
                    onUndoAppeal = { b ->
                        sent.remove(appealKey(b.id))
                        save()
                    },
                    onTimerToggle = {
                        val now = System.currentTimeMillis()
                        if ((sent[TIMER_SINCE] ?: 0L) > 0L) timerPause(sent, now) else timerTouch(sent, now)
                        save()
                    },
                    onTimerAdjust = { d ->
                        timerAdjust(sent, d, System.currentTimeMillis())
                        save()
                    },
                    onTimerExpire = {
                        timerPause(sent, System.currentTimeMillis())
                        save()
                    }
                )
            }
        }
    }
}
