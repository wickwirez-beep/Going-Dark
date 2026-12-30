package com.wickwirez.goingdark

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    brokers: List<Broker>,
    results: Map<String, BrokerResult>,
    sent: Map<String, Long>,
    profile: Profile,
    listState: LazyListState,
    todoOnly: Boolean,
    onTodoToggle: () -> Unit,
    overdueOnly: Boolean,
    onOverdueToggle: () -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    searchState: LazyListState,
    onScan: () -> Unit,
    onProfile: () -> Unit,
    onHelp: () -> Unit,
    onStartNext: () -> Unit,
    onFinalSent: (Broker) -> Unit,
    onOptOut: (Broker, String) -> Unit,
    onExternal: (String) -> Unit,
    onMarkSent: (Broker) -> Unit,
    onSetManual: (Broker, Boolean) -> Unit,
    onSetNone: (Broker, Boolean) -> Unit,
    onSetRemoved: (Broker, Boolean) -> Unit,
    onSetReported: (Broker, Boolean) -> Unit,
    onSetPending: (Broker, Boolean) -> Unit,
    onAppeal: (Broker) -> Unit,
    onUndoAppeal: (Broker) -> Unit,
    onTimerToggle: () -> Unit,
    onTimerAdjust: (Long) -> Unit,
    onTimerExpire: () -> Unit
) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val siteRows = brokers.filter { it.search.isNotEmpty() }
    val scanList = siteRows.filter { !it.hand }
    val formOnly = brokers.filter { it.search.isEmpty() }
    val listed = scanList.count {
        sent[removedKey(it.id)] == null && (sent[manualKey(it.id)] != null || results[it.id]?.status == Status.LISTED)
    }
    val clear = scanList.count {
        sent[manualKey(it.id)] == null && results[it.id]?.status == Status.CLEAR
    }
    val unsentCount = brokers.count { isUnsent(it, sent) }
    val scanned = scanList.count { sent[manualKey(it.id)] != null || results[it.id] != null }
    val now = System.currentTimeMillis()
    val todoCount = brokers.count { needsAction(it, results, sent, now) }
    // Rows whose 45 days (or 60 days of an appeal) ran out and that still need you, longest overdue first.
    val overdueCount = brokers.count { isOverdue(it, results, sent, now) }
    // Overdue rows that have an email address and no final notice yet: START NEXT OVERDUE sends these one by one.
    val overdueMailCount = brokers.count { canFinalByEmail(it, results, sent, now) }
    // Overdue rows ready for the Texas AG, longest overdue first. REPORT NEXT walks through these one by one.
    val reportAll = brokers.filter { canReport(it, results, sent, now) }
        .sortedByDescending { overdueDays(it, sent, now) }
    // Verified rows (every step done) come first; REPORT NEXT only walks through those.
    val reportRows = reportAll.sortedByDescending { reportChecks(it, results, sent, now).all { c -> c.second } }
    val reportReady = reportRows.filter { reportChecks(it, results, sent, now).all { c -> c.second } }
    var lastReport by remember { mutableStateOf<Broker?>(null) }
    var showPick by remember { mutableStateOf(false) }
    var showDone by remember { mutableStateOf(false) }
    val reportedRows = brokers.filter { sent[reportedKey(it.id)] != null }
        .sortedByDescending { sent[reportedKey(it.id)] ?: 0L }
    // The search box looks through every row, even with SHOW TO-DO ONLY on.
    val words = searchWords(query)
    val searching = words.isNotEmpty()
    val hay = remember(brokers) { brokers.associate { it.id to it.searchText() } }
    val found: (Broker) -> Boolean = { b -> words.all { (hay[b.id] ?: "").contains(it) } }
    val shownSites = when {
        searching -> siteRows.filter(found)
        overdueOnly -> siteRows.filter { isOverdue(it, results, sent, now) }
            .sortedByDescending { overdueDays(it, sent, now) }
        todoOnly -> siteRows.filter { needsAction(it, results, sent, now) }
        else -> siteRows
    }
    val shownForms = when {
        searching -> formOnly.filter(found)
        overdueOnly -> formOnly.filter { isOverdue(it, results, sent, now) }
            .sortedByDescending { overdueDays(it, sent, now) }
        todoOnly -> formOnly.filter { needsAction(it, results, sent, now) }
        else -> formOnly
    }
    // Where each row that still needs you sits in the list below, for the NEXT TO-DO button.
    val todoAt = ArrayList<Int>()
    shownSites.forEachIndexed { i, b -> if (needsAction(b, results, sent, now)) todoAt.add(1 + i) }
    shownForms.forEachIndexed { i, b -> if (needsAction(b, results, sent, now)) todoAt.add(2 + shownSites.size + i) }
    val scope = rememberCoroutineScope()
    val complaintCopied = "Complaint copied. Paste it into the description box on the AG's form."
    val next = nextDeadline(brokers, results, sent, now)
    // Copies a ready-made complaint, then opens the Texas Attorney General's form to paste it into.
    val report: (Broker, String) -> Unit = { b, links ->
        val t = System.currentTimeMillis()
        copyText(ctx, "Complaint", b.complaintText(profile, firstSent(sent, b.id) ?: t, t, links))
        Toast.makeText(ctx, complaintCopied, Toast.LENGTH_LONG).show()
        onExternal(AG_COMPLAINT)
    }
    // Copies the appeal, opens it as an email when the company has an address, and starts the 60 days.
    val appeal: (Broker, String) -> Unit = { b, links ->
        val t = System.currentTimeMillis()
        val first = firstSent(sent, b.id) ?: t
        copyText(ctx, "Appeal", b.appealBody(profile, first, links))
        if (b.email.isNotEmpty()) {
            Toast.makeText(ctx, "Appeal copied too. If they refused by email, you can paste it into a reply instead.", Toast.LENGTH_LONG).show()
            onExternal(b.appealMailto(profile, first, links))
        } else {
            Toast.makeText(ctx, "Appeal copied. Paste it into a reply to their refusal, or into their appeal form.", Toast.LENGTH_LONG).show()
        }
        onAppeal(b)
    }
    // Copies a reply that refuses to send ID, and opens it as an email when the company has an address.
    val noId: (Broker, String) -> Unit = { b, links ->
        val first = firstSent(sent, b.id) ?: System.currentTimeMillis()
        copyText(ctx, "Reply", b.noIdBody(profile, first, links))
        if (b.email.isNotEmpty()) {
            Toast.makeText(ctx, "Reply copied too. If they asked by email, you can paste it into a reply instead.", Toast.LENGTH_LONG).show()
            onExternal(b.noIdMailto(profile, first, links))
        } else {
            Toast.makeText(ctx, "Reply copied. Paste it into a reply to their email, or into their form.", Toast.LENGTH_LONG).show()
        }
    }
    val appealReport: (Broker, String, Boolean) -> Unit = { b, links, denied ->
        val t = System.currentTimeMillis()
        copyText(
            ctx, "Complaint",
            b.appealComplaintText(profile, firstSent(sent, b.id) ?: t, sent[appealKey(b.id)] ?: t, t, denied, links)
        )
        Toast.makeText(ctx, complaintCopied, Toast.LENGTH_LONG).show()
        onExternal(AG_COMPLAINT)
    }
    // Back clears the search and puts you back in the full list where you were.
    BackHandler(enabled = query.isNotEmpty()) { onQuery("") }
    // Dragging the list puts the keyboard away, so the rows get the whole screen.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) focus.clearFocus() }
    }
    LaunchedEffect(searchState) {
        searchState.interactionSource.interactions.collect { if (it is DragInteraction.Start) focus.clearFocus() }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
    SearchBox(
        query,
        onQuery = { q ->
            onQuery(q)
            // New words: show their results from the top.
            scope.launch { searchState.scrollToItem(0) }
        },
        onSearch = { focus.clearFocus() }
    )
    // Search results keep their own place, so clearing the search takes you back to where you were in the list.
    key(searching) {
    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), state = if (searching) searchState else listState) {
        if (searching) item {
            val n = shownSites.size + shownForms.size
            Text(
                if (n == 0) "NO MATCH" else if (n == 1) "1 MATCH" else "$n MATCHES",
                color = if (n == 0) Amber else Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                fontFamily = Mono, modifier = Modifier.padding(vertical = 4.dp)
            )
            if (n == 0) {
                Text(
                    "Try part of the company's name, or the website the email came from, like spokeo.com.",
                    color = Dim, fontSize = 12.sp
                )
            }
        }
        if (!searching) item {
            Spacer(Modifier.height(18.dp))
            Text(
                "GOING DARK", color = Cyan, fontSize = 30.sp, fontWeight = FontWeight.Black,
                fontFamily = Mono, letterSpacing = 4.sp
            )
            Text("data broker hunter  //  by Wick", color = Dim, fontSize = 12.sp, fontFamily = Mono)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(listed, "LISTED", Pink, Modifier.weight(1f))
                Stat(clear, "NOT FOUND", Green, Modifier.weight(1f))
                Stat(scanned - listed - clear, "UNVERIFIED", Amber, Modifier.weight(1f))
                Stat(scanList.size - scanned, "NOT SCANNED", Dim, Modifier.weight(1f))
            }
            if (next != null) {
                Spacer(Modifier.height(8.dp))
                Text(nextDeadlineText(next), color = Ink, fontSize = 13.sp)
            }
            Spacer(Modifier.height(10.dp))
            PrivacyPanel(brokers, results, sent, now)
            Spacer(Modifier.height(10.dp))
            TimerPanel(sent, onTimerToggle, onTimerAdjust, onTimerExpire)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onScan, enabled = profile.ready,
                modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(10.dp)
            ) {
                Text("RUN SCAN", fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            if (unsentCount > 0) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onStartNext, enabled = profile.ready,
                    modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(10.dp)
                ) {
                    Text("START NEXT UNSENT ($unsentCount LEFT)", fontFamily = Mono, fontWeight = FontWeight.Bold)
                }
            }
            if (overdueMailCount > 0) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val nb = brokers.firstOrNull { canFinalByEmail(it, results, sent, now) }
                        if (nb != null) {
                            val t = System.currentTimeMillis()
                            onExternal(nb.finalMailto(profile, firstSent(sent, nb.id) ?: t, t, clipLink(ctx, nb)))
                            onFinalSent(nb)
                        }
                    },
                    enabled = profile.ready,
                    modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(10.dp)
                ) {
                    Text("START NEXT OVERDUE ($overdueMailCount LEFT)", fontFamily = Mono, fontWeight = FontWeight.Bold)
                }
            }
            val lr = lastReport
            if (lr != null || reportRows.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                if (lr != null) {
                    Button(
                        onClick = { onSetReported(lr, true); lastReport = null },
                        modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("I SUBMITTED IT: " + lr.name.uppercase(), fontFamily = Mono, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "For the AG's form:\nBusiness: " + lr.name.substringBefore(" (") + "\n" + reportDetails(lr),
                        color = Cyan, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (reportRows.isNotEmpty()) {
                    Button(
                        onClick = {
                            val nb = reportReady.first()
                            report(nb, clipLink(ctx, nb))
                            lastReport = nb
                        },
                        enabled = profile.ready && reportReady.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("REPORT NEXT TO TEXAS AG (${reportReady.size} VERIFIED, ${reportRows.size} LISTED)", fontFamily = Mono, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showPick = true },
                        enabled = profile.ready,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("CHOOSE WHICH COMPANY TO REPORT", fontFamily = Mono, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (reportedRows.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showDone = true },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)
                ) {
                    Text("REPORTED TO TEXAS AG (" + reportedRows.size + ")", fontFamily = Mono, fontWeight = FontWeight.Bold, color = Cyan)
                }
            }
            if (showDone) {
                AlertDialog(
                    onDismissRequest = { showDone = false },
                    confirmButton = { TextButton(onClick = { showDone = false }) { Text("CLOSE") } },
                    title = { Text("Reported to the AG (" + reportedRows.size + ")", fontFamily = Mono, fontSize = 16.sp) },
                    text = {
                        LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            items(reportedRows, key = { it.id }) { b ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(b.name, fontWeight = FontWeight.Bold)
                                        Text("Reported " + dateText(sent[reportedKey(b.id)] ?: 0L), color = Cyan, fontSize = 12.sp)
                                    }
                                    TextButton(onClick = { onSetReported(b, false) }) { Text("UNDO", color = Dim) }
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                )
            }
            if (showPick) {
                AlertDialog(
                    onDismissRequest = { showPick = false },
                    confirmButton = { TextButton(onClick = { showPick = false }) { Text("CLOSE") } },
                    title = { Text("Pick a company to report (${reportRows.size})", fontFamily = Mono, fontSize = 16.sp) },
                    text = {
                        LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            items(reportRows, key = { it.id }) { b ->
                                val checks = reportChecks(b, results, sent, now)
                                val ok = checks.all { it.second }
                                Column(
                                    Modifier.fillMaxWidth()
                                        .clickable {
                                            if (ok) {
                                                showPick = false
                                                report(b, clipLink(ctx, b))
                                                lastReport = b
                                            } else {
                                                Toast.makeText(ctx, "A step is missing for " + b.name + ". See the red line.", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                        .padding(vertical = 10.dp)
                                ) {
                                    Text(b.name, fontWeight = FontWeight.Bold)
                                    Text(reportDetails(b), color = Dim, fontSize = 12.sp)
                                    Text(
                                        if (ok) "VERIFIED: READY TO REPORT" else "NOT READY: STEP MISSING",
                                        color = if (ok) Green else Pink, fontSize = 12.sp, fontWeight = FontWeight.Bold
                                    )
                                    checks.forEach { c ->
                                        Text((if (c.second) "\u2713 " else "\u2717 ") + c.first, color = if (c.second) Green else Pink, fontSize = 11.sp)
                                    }
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onProfile, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)
            ) {
                Text("EDIT MY DETAILS", fontFamily = Mono)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    copyText(ctx, "Going Dark report", buildReport(brokers, results, sent))
                    Toast.makeText(ctx, "Report copied", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)
            ) {
                Text("COPY REPORT", fontFamily = Mono)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onHelp, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)
            ) {
                Text("HELP AND GUIDE", fontFamily = Mono)
            }
            Spacer(Modifier.height(10.dp))
            Text("Find sites this app does not know about:", color = Dim, fontSize = 12.sp)
            val phoneSearch = googlePhoneUrl(profile)
            if (phoneSearch.isNotEmpty()) {
                RowButtonPair(
                    "GOOGLE NAME", { onExternal(googleNameUrl(profile)) },
                    "GOOGLE PHONE", { onExternal(phoneSearch) }
                )
            } else {
                RowButton("GOOGLE MY NAME") { onExternal(googleNameUrl(profile)) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onTodoToggle, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)
            ) {
                Text(if (todoOnly) "SHOW ALL ROWS" else "SHOW TO-DO ONLY (" + todoCount + ")", fontFamily = Mono)
            }
            if (overdueCount > 0 || overdueOnly) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOverdueToggle, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        if (overdueOnly) "SHOW ALL ROWS" else "SHOW OVERDUE ONLY (" + overdueCount + ")",
                        fontFamily = Mono, color = Amber
                    )
                }
            }
            if (overdueOnly && overdueCount > 0) {
                Text(
                    "Longest overdue first. Each row says what to tap. If a company replied, tap what they said " +
                        "instead (REMOVED: THEY CONFIRMED, THEY WANT ID, THEY SAID NO).",
                    color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (overdueOnly && overdueCount == 0) {
                Text("Nobody is overdue right now.", color = Green, fontSize = 13.sp)
            }
            if (todoOnly && !overdueOnly && todoCount == 0) {
                Text("Nothing needs you right now.", color = Green, fontSize = 13.sp)
            }
            Spacer(Modifier.height(14.dp))
        }
        items(shownSites, key = { it.id }) { b ->
            val r = results[b.id]
            val first = firstSent(sent, b.id)
            val goneAt = sent[goneKey(b.id)]
            Column {
            BrokerRow(
                b, r, first, sent[b.id], sent[manualKey(b.id)] != null, sent[noneKey(b.id)],
                sent[appealKey(b.id)], goneAt, isBack(b, r, sent), backNeedsYou(b, r, sent), sent[removedKey(b.id)],
                sent[reportedKey(b.id)], sent[pendingKey(b.id)],
                onOpen = { url -> onExternal(url) },
                onOptOut = { url -> onOptOut(b, url) },
                onSearchInBrowser = { onExternal(b.buildUrl(profile)) },
                onOptOutInBrowser = { onExternal(b.optOut) },
                onEmail = { url -> onExternal(b.mailto(profile, url.ifEmpty { clipLink(ctx, b) })) },
                onMarkSent = { onMarkSent(b) },
                onSetManual = { on -> onSetManual(b, on) },
                onSetNone = { on -> onSetNone(b, on) },
                onSetRemoved = { on -> onSetRemoved(b, on) },
                onSetReported = { on -> onSetReported(b, on) },
                onSetPending = { on -> onSetPending(b, on) },
                onReport = { url -> report(b, url.ifEmpty { clipLink(ctx, b) }) },
                onFinal = { url ->
                    val t = System.currentTimeMillis()
                    onExternal(b.finalMailto(profile, first ?: t, t, url.ifEmpty { clipLink(ctx, b) }))
                    onFinalSent(b)
                },
                onNoId = { url -> noId(b, url.ifEmpty { clipLink(ctx, b) }) },
                onAppeal = { url -> appeal(b, url.ifEmpty { clipLink(ctx, b) }) },
                onUndoAppeal = { onUndoAppeal(b) },
                onAppealReport = { url, denied -> appealReport(b, url.ifEmpty { clipLink(ctx, b) }, denied) },
                onRepeat = { url ->
                    val t = System.currentTimeMillis()
                    onExternal(b.repeatMailto(profile, first ?: t, goneAt ?: t, r?.checkedAt ?: t, url))
                },
                onRelistReport = { url ->
                    val t = System.currentTimeMillis()
                    copyText(ctx, "Complaint", b.relistComplaintText(profile, first ?: t, goneAt ?: t, r?.checkedAt ?: t, url))
                    Toast.makeText(ctx, complaintCopied, Toast.LENGTH_LONG).show()
                    onExternal(AG_COMPLAINT)
                },
                detail = if (searching) b.contact() else ""
            )
            if (overdueOnly && !searching) OverdueHint(b, sent, now)
            FollowUpNote(b, sent, now)
            HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 10.dp), thickness = 2.dp, color = Cyan.copy(alpha = 0.35f))
            }
        }
        if (!searching) item {
            Spacer(Modifier.height(18.dp))
            Text("OPT-OUT ONLY", color = Cyan, fontSize = 16.sp, fontWeight = FontWeight.Black, fontFamily = Mono)
            Text(
                "These cannot be scanned. Each button opens the removal page or a filled-in email. " +
                    "Tap NOT LISTED when a site has nothing on you. Tap REMOVED once a company confirms it deleted you.",
                color = Dim, fontSize = 12.sp
            )
            Spacer(Modifier.height(6.dp))
        }
        items(shownForms, key = { it.id }) { b ->
            Column {
            FormRow(
                b, firstSent(sent, b.id), sent[b.id], sent[noneKey(b.id)], sent[appealKey(b.id)], sent[removedKey(b.id)],
                sent[reportedKey(b.id)], sent[pendingKey(b.id)],
                onOptOut = { onOptOut(b, "") },
                onBrowser = { onExternal(b.optOut) },
                onEmail = {
                    val link = clipLink(ctx, b)
                    if (link.isNotEmpty()) Toast.makeText(ctx, "Your copied link is in the email", Toast.LENGTH_SHORT).show()
                    onExternal(b.mailto(profile, link))
                },
                onFind = { onExternal(b.findUrl(profile)) },
                onReport = { report(b, clipLink(ctx, b)) },
                onFinal = {
                    val t = System.currentTimeMillis()
                    onExternal(b.finalMailto(profile, firstSent(sent, b.id) ?: t, t, clipLink(ctx, b)))
                    onFinalSent(b)
                },
                onMarkSent = { onMarkSent(b) },
                onSetNone = { on -> onSetNone(b, on) },
                onSetRemoved = { on -> onSetRemoved(b, on) },
                onSetReported = { on -> onSetReported(b, on) },
                onSetPending = { on -> onSetPending(b, on) },
                onNoId = { noId(b, clipLink(ctx, b)) },
                onAppeal = { appeal(b, clipLink(ctx, b)) },
                onUndoAppeal = { onUndoAppeal(b) },
                onAppealReport = { denied -> appealReport(b, clipLink(ctx, b), denied) },
                detail = if (searching) b.contact() else ""
            )
            if (overdueOnly && !searching) OverdueHint(b, sent, now)
            FollowUpNote(b, sent, now)
            HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 10.dp), thickness = 2.dp, color = Cyan.copy(alpha = 0.35f))
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    }
    // Always on screen, except during a search: hops to the next row that still needs you, and wraps round at the end.
    if (!searching && todoAt.isNotEmpty()) {
        Button(
            onClick = {
                val here = listState.firstVisibleItemIndex
                // At the bottom of the list every row below is already on screen, so go back round to the first.
                val next = if (listState.canScrollForward) todoAt.firstOrNull { it > here } else null
                val target = next ?: todoAt[0]
                scope.launch { listState.animateScrollToItem(target) }
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), shape = RoundedCornerShape(10.dp)
        ) {
            Text("NEXT TO-DO (" + todoAt.size + " LEFT)", fontFamily = Mono, fontWeight = FontWeight.Bold)
        }
    }
    }
}

// Stays at the top of the screen. Type part of a company's name, the address an email came from, or a website, and
// the list shows only the rows that match.
@Composable
fun SearchBox(query: String, onQuery: (String) -> Unit, onSearch: () -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
        placeholder = { Text("Search company, email or website", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = if (query.isEmpty()) null else {
            { TextButton(onClick = { onQuery("") }) { Text("CLEAR", fontFamily = Mono) } }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() })
    )
}

// Days past their deadline: 45 days from your first request, or 60 days from your appeal. Zero when not late.
fun overdueDays(b: Broker, sent: Map<String, Long>, now: Long): Int {
    val due = deadlineAt(b, sent) ?: return 0
    return maxOf(0, daysBetween(due, now))
}

// Their time is up and the row still needs you.
fun isOverdue(b: Broker, results: Map<String, BrokerResult>, sent: Map<String, Long>, now: Long): Boolean =
    timeUp(b, sent, now) && needsAction(b, results, sent, now)

// Overdue, has an email address, and no final notice or resend yet (those rows are waiting, so needsAction is false).
fun canFinalByEmail(b: Broker, results: Map<String, BrokerResult>, sent: Map<String, Long>, now: Long): Boolean =
    b.email.isNotEmpty() && !b.tool && sent[appealKey(b.id)] == null && isOverdue(b, results, sent, now)

// Overdue and ready for the Texas AG: the final notice or resend wait is over, there is no email for a final notice,
// or their time to answer your appeal ran out.
fun canReport(b: Broker, results: Map<String, BrokerResult>, sent: Map<String, Long>, now: Long): Boolean =
    isOverdue(b, results, sent, now) &&
        (b.email.isEmpty() || sent[appealKey(b.id)] != null || followUp(b, sent) != null)

// Every step a row must have passed before it goes to the Texas AG. Each pair is the line to show and whether it is done.
fun reportChecks(b: Broker, results: Map<String, BrokerResult>, sent: Map<String, Long>, now: Long): List<Pair<String, Boolean>> {
    val out = ArrayList<Pair<String, Boolean>>()
    val first = firstSent(sent, b.id)
    out.add(Pair(if (first != null) "Request sent " + dateText(first) else "Request never sent", first != null))
    val due = first != null && daysLeft(first, now) < 0
    out.add(Pair(if (first != null && due) "45 days ended " + dateText(dueAt(first)) else "45 days not over yet", due))
    val appealAt = sent[appealKey(b.id)]
    val f = followUp(b, sent)
    if (appealAt != null) {
        out.add(Pair("Appeal sent " + dateText(appealAt), true))
        val over = appealDaysLeft(appealAt, now) < 0
        out.add(Pair(if (over) "60-day appeal wait ended " + dateText(addDays(appealAt, APPEAL_DAYS)) else "60-day appeal wait not over", over))
    } else if (f != null) {
        val what = if (f.second == FINAL_WAIT_DAYS) "Final notice sent " else "Request sent again "
        out.add(Pair(what + dateText(f.first), true))
        val end = addDays(f.first, f.second)
        val over = now >= end
        out.add(Pair(if (over) f.second.toString() + "-day wait ended " + dateText(end) else f.second.toString() + "-day wait ends " + dateText(end), over))
    } else if (b.email.isEmpty()) {
        out.add(Pair("No email on file, so no final notice possible", true))
    } else {
        out.add(Pair("Final notice not sent yet", false))
    }
    val blocked = sent[removedKey(b.id)] != null || sent[pendingKey(b.id)] != null || sent[noneKey(b.id)] != null
    out.add(Pair(if (blocked) "Marked removed, pending or not listed. Not a silent company" else "No reply or removal logged", !blocked))
    val done = sent[reportedKey(b.id)] != null
    out.add(Pair(if (done) "Already reported" else "Not reported before", !done))
    return out
}

// Website and email lines for the Texas AG's form, taken from the row.
fun reportDetails(b: Broker): String {
    val host = try { android.net.Uri.parse(b.optOut).host.orEmpty().removePrefix("www.") } catch (e: Exception) { "" }
    val site = if (host.isNotEmpty()) "Website: $host" else "Website: (none on file)"
    val mail = if (b.email.isNotEmpty()) "Email: " + b.email else "Email: (none on file)"
    return site + "\n" + mail
}

// One plain line above an overdue row: what to tap, depending on whether the company has an email address.
@Composable
fun OverdueHint(b: Broker, sent: Map<String, Long>, now: Long) {
    val days = overdueDays(b, sent, now)
    val late = if (days == 1) "1 day overdue" else "$days days overdue"
    val what = when {
        sent[appealKey(b.id)] != null ->
            "Their time to answer your appeal ran out. Tap REPORT TO TEXAS AG."
        b.email.isNotEmpty() ->
            "No answer in 45 days. Tap SEND FINAL NOTICE. If they stay silent for two more weeks, tap REPORT TO TEXAS AG."
        else ->
            "No email address on file, so no final notice. Resubmit their form (OPT-OUT AGAIN, or OPT OUT IN BROWSER). " +
                "If they stay silent for a week after that, tap REPORT TO TEXAS AG."
    }
    Text(
        late.uppercase() + ": " + what, color = Amber, fontSize = 12.sp,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp)
    )
}
