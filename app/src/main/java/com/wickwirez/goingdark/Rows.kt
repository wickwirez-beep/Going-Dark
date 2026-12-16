package com.wickwirez.goingdark

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Stat(n: Int, title: String, color: Color, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).background(Panel).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(n.toString(), color = color, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = Mono)
        Text(title, color = Dim, fontSize = 9.sp, maxLines = 1)
    }
}

@Composable
fun RowButton(text: String, primary: Boolean = false, onClick: () -> Unit) {
    val m = Modifier.fillMaxWidth().padding(top = 4.dp)
    if (primary) {
        Button(onClick = onClick, modifier = m, shape = RoundedCornerShape(8.dp)) {
            Text(text, fontFamily = Mono, fontWeight = FontWeight.Bold)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = m, shape = RoundedCornerShape(8.dp)) {
            Text(text, fontFamily = Mono)
        }
    }
}

// Two buttons side by side, so the row does not grow taller.
@Composable
fun RowButtonPair(left: String, onLeft: () -> Unit, right: String, onRight: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = onLeft, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Text(left, fontFamily = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
            onClick = onRight, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Text(right, fontFamily = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// For a request you have sent: push back when they want your ID, appeal a refusal, then take a denied or ignored
// appeal to the Attorney General.
@Composable
fun AppealBlock(
    appealAt: Long?,
    now: Long,
    onNoId: () -> Unit,
    onAppeal: () -> Unit,
    onUndoAppeal: () -> Unit,
    onAppealReport: (Boolean) -> Unit
) {
    if (appealAt == null) {
        RowButtonPair("THEY WANT ID", onNoId, "THEY SAID NO", onAppeal)
    } else {
        val late = appealDaysLeft(appealAt, now) < 0
        Text(
            "Appeal sent " + dateText(appealAt) + ". " + appealSentence(appealAt, now),
            color = if (late) Amber else Green, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
        )
        if (late) {
            RowButton("REPORT TO TEXAS AG") { onAppealReport(false) }
        } else {
            RowButton("DENIED: REPORT TO TEXAS AG") { onAppealReport(true) }
        }
        RowButtonPair("APPEAL AGAIN", onAppeal, "UNDO APPEAL", onUndoAppeal)
    }
}

// Once their time is up: file a complaint with the Texas AG, then mark it so the row stops asking.
@Composable
fun ReportBlock(
    reportedAt: Long?,
    hasEmail: Boolean,
    onReport: () -> Unit,
    onFinal: () -> Unit,
    onSetReported: (Boolean) -> Unit
) {
    if (reportedAt != null) {
        Text(
            "Reported to the Texas AG on " + dateText(reportedAt) + ". Waiting on them.",
            color = Cyan, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
        )
        RowButton("UNDO REPORTED") { onSetReported(false) }
    } else {
        RowButton("REPORT TO TEXAS AG") { onReport() }
        RowButton("MARK AS REPORTED") { onSetReported(true) }
        if (hasEmail) RowButton("SEND FINAL NOTICE") { onFinal() }
    }
}

// They replied but have not finished: record it so the row says so. Their 45 days still count.
@Composable
fun PendingBlock(pendingAt: Long?, onSetPending: (Boolean) -> Unit) {
    if (pendingAt != null) {
        Text(
            "They replied on " + dateText(pendingAt) + " but have not finished. Waiting on them.",
            color = Cyan, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
        )
        RowButton("UNDO PENDING") { onSetPending(false) }
    } else {
        RowButton("PENDING: THEY REPLIED") { onSetPending(true) }
    }
}

@Composable
fun BrokerRow(
    b: Broker,
    r: BrokerResult?,
    sentAt: Long?,
    lastAt: Long?,
    manual: Boolean,
    noneAt: Long?,
    appealAt: Long?,
    goneAt: Long?,
    back: Boolean,
    backNeedsYou: Boolean,
    removedAt: Long?,
    reportedAt: Long?,
    pendingAt: Long?,
    onOpen: (String) -> Unit,
    onOptOut: (String) -> Unit,
    onSearchInBrowser: () -> Unit,
    onOptOutInBrowser: () -> Unit,
    onEmail: (String) -> Unit,
    onMarkSent: () -> Unit,
    onSetManual: (Boolean) -> Unit,
    onSetNone: (Boolean) -> Unit,
    onSetRemoved: (Boolean) -> Unit,
    onSetReported: (Boolean) -> Unit,
    onSetPending: (Boolean) -> Unit,
    onReport: (String) -> Unit,
    onFinal: (String) -> Unit,
    onNoId: (String) -> Unit,
    onAppeal: (String) -> Unit,
    onUndoAppeal: () -> Unit,
    onAppealReport: (String, Boolean) -> Unit,
    onRepeat: (String) -> Unit,
    onRelistReport: (String) -> Unit,
    detail: String = ""
) {
    val ctx = LocalContext.current
    val listed = manual || (r != null && r.status == Status.LISTED)
    val best = r?.listings?.firstOrNull { it.strong } ?: r?.listings?.firstOrNull()
    val link = best?.url ?: ""
    // Every listing that clearly matches you goes into an email request.
    val mine = r?.listings?.filter { it.strong }?.map { it.url }.orEmpty()
        .ifEmpty { if (link.isEmpty()) emptyList() else listOf(link) }
    val links = mine.joinToString("\n")
    val now = System.currentTimeMillis()
    val late = sentAt != null && daysLeft(sentAt, now) < 0
    // Their time is up: the 45 days of a request, or the 60 days of an appeal.
    val timeUp = if (appealAt != null) appealDaysLeft(appealAt, now) < 0 else late
    val label = when {
        removedAt != null -> "REMOVED"
        reportedAt != null -> "REPORTED"
        pendingAt != null -> "PENDING"
        b.hand -> if (noneAt != null) "NOT LISTED"
        else if (sentAt != null) (if (appealAt != null) appealDueText(appealAt, now) else dueText(sentAt, now)).uppercase()
        else "CHECK BY HAND"
        manual -> "LISTED"
        back -> "BACK AGAIN"
        else -> rowLabel(r, sentAt)
    }
    val labelColor = when {
        removedAt != null -> Green
        reportedAt != null -> Cyan
        pendingAt != null -> Cyan
        b.hand -> if (noneAt != null || (sentAt != null && !timeUp)) Green else Amber
        manual -> Pink
        else -> statusColor(r?.status)
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp))
            .background(if (reportedAt != null) Color(0xFF0A2630) else Panel)
            .then(if (reportedAt != null) Modifier.border(2.dp, Cyan, RoundedCornerShape(10.dp)) else Modifier)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(b.name, color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(label, color = labelColor, fontSize = 12.sp, fontFamily = Mono)
        }
        if (detail.isNotEmpty()) {
            Text(detail, color = Dim, fontSize = 11.sp, fontFamily = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (removedAt != null) {
            Text(
                "Removed: they confirmed it on " + dateText(removedAt) + ". Nothing more to do here.",
                color = Green, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
            )
            RowButton("UNDO REMOVED") { onSetRemoved(false) }
        } else if (b.hand) {
            Text(
                if (b.needsId) "This company finds you only by your phone advertising ID, not your name. Copy the ID from Ads settings and send it with your request. Do not delete or reset the ID until they answer, or they cannot match you." else "This site blocks the app's browser, so scans skip it. Check it in your own browser.",
                color = Dim, fontSize = 12.sp
            )
            if (noneAt != null) {
                Text("Marked not listed " + dateText(noneAt), color = Green, fontSize = 12.sp)
            } else if (sentAt != null) {
                Text(sentLine(sentAt, lastAt, now), color = if (late && appealAt == null) Amber else Green, fontSize = 12.sp)
                RowButton("REMOVED: THEY CONFIRMED", primary = true) { onSetRemoved(true) }
                PendingBlock(pendingAt, onSetPending)
                if (late && appealAt == null) {
                    ReportBlock(reportedAt, b.email.isNotEmpty(), { onReport("") }, { onFinal("") }, onSetReported)
                }
            }
            if (b.needsId) AdsSettingsButton() else RowButton("CHECK IN BROWSER") { onSearchInBrowser() }
            if (noneAt != null) {
                RowButton("UNDO NOT LISTED") { onSetNone(false) }
            } else {
                if (b.optOut.isNotEmpty()) RowButton("OPT OUT IN BROWSER") { onOptOutInBrowser() }
                if (sentAt == null) {
                    RowButtonPair("MARK AS SENT", onMarkSent, "NOT LISTED", { onSetNone(true) })
                    RowButton("REMOVED: THEY CONFIRMED") { onSetRemoved(true) }
                } else {
                    RowButton("NOT LISTED") { onSetNone(true) }
                    AppealBlock(
                        appealAt, now, { onNoId("") }, { onAppeal("") }, onUndoAppeal,
                        { denied -> onAppealReport("", denied) }
                    )
                }
            }
        } else {
            if (b.needsId) NeedsIdNote()
            if (manual) {
                Text(
                    "Marked as listed by you. The scan cannot see this record, so check the site by hand.",
                    color = Amber, fontSize = 12.sp
                )
            } else if (r != null && r.note.isNotEmpty()) {
                Text(r.note, color = Dim, fontSize = 12.sp)
            }
            if (r != null) {
                for (l in r.listings) {
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clickable { onOpen(l.url) }) {
                        Text(
                            if (l.strong) "STRONG MATCH" else "POSSIBLE MATCH",
                            color = if (l.strong) Pink else Amber, fontSize = 11.sp, fontFamily = Mono
                        )
                        Text(l.text, color = Ink, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text("Tap to open the listing", color = Cyan, fontSize = 11.sp)
                    }
                }
            }
            if (sentAt != null && listed) {
                Text(
                    sentLine(sentAt, lastAt, now),
                    color = if (late && appealAt == null) Amber else Green, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                if (late && appealAt == null) {
                    ReportBlock(reportedAt, b.email.isNotEmpty(), { onReport(links) }, { onFinal(links) }, onSetReported)
                }
            }
            RowButton("REMOVED: THEY CONFIRMED", primary = sentAt != null) { onSetRemoved(true) }
            if (sentAt != null && listed) PendingBlock(pendingAt, onSetPending)
            if (back && goneAt != null) {
                Text(
                    "This site dropped you: scans on two different days did not find you, the last on " +
                        dateText(goneAt) + ". Now it lists you again. Open the listing above to make sure it is " +
                        "you before you send anything.",
                    color = Pink, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
                )
                if (b.email.isNotEmpty()) RowButton("SEND REPEAT DEMAND", primary = true) { onRepeat(links) }
                RowButton("REPORT RE-LISTING TO TEXAS AG") { onRelistReport(links) }
                if (backNeedsYou) RowButton("I SENT IT AGAIN") { onMarkSent() }
            }
            if (listed) {
                if (b.optOut.isNotEmpty()) {
                    RowButton(if (sentAt != null) "OPEN OPT-OUT AGAIN" else "START OPT-OUT", primary = true) {
                        onOptOut(link)
                    }
                    RowButton("OPT OUT IN BROWSER") {
                        if (link.isNotEmpty()) copyText(ctx, "Listing link", link)
                        onOptOutInBrowser()
                    }
                }
                if (b.email.isNotEmpty()) RowButton("SEND EMAIL REQUEST") { onEmail(links) }
                if (sentAt == null) RowButton("MARK AS SENT") { onMarkSent() }
                if (sentAt != null) {
                    AppealBlock(
                        appealAt, now, { onNoId(links) }, { onAppeal(links) }, onUndoAppeal,
                        { denied -> onAppealReport(links, denied) }
                    )
                }
            }
            if (manual) RowButton("NO LONGER LISTED") { onSetManual(false) }
            if (!manual && r != null && r.status == Status.CLEAR) {
                Text(
                    "Open the search page to double-check",
                    color = Cyan, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp).clickable { onSearchInBrowser() }
                )
                RowButton("I'M LISTED HERE") { onSetManual(true) }
            }
            if (!manual && r != null && (r.status == Status.BLOCKED || r.status == Status.UNKNOWN)) {
                if (b.needsId) AdsSettingsButton() else RowButton("CHECK IN BROWSER") { onSearchInBrowser() }
                if (b.optOut.isNotEmpty()) RowButton("OPT OUT IN BROWSER") { onOptOutInBrowser() }
                RowButton("I'M LISTED HERE") { onSetManual(true) }
            }
        }
    }
}

@Composable
fun FormRow(
    b: Broker,
    sentAt: Long?,
    lastAt: Long?,
    noneAt: Long?,
    appealAt: Long?,
    removedAt: Long?,
    reportedAt: Long?,
    pendingAt: Long?,
    onOptOut: () -> Unit,
    onBrowser: () -> Unit,
    onEmail: () -> Unit,
    onFind: () -> Unit,
    onReport: () -> Unit,
    onFinal: () -> Unit,
    onMarkSent: () -> Unit,
    onSetNone: (Boolean) -> Unit,
    onSetRemoved: (Boolean) -> Unit,
    onSetReported: (Boolean) -> Unit,
    onSetPending: (Boolean) -> Unit,
    onNoId: () -> Unit,
    onAppeal: () -> Unit,
    onUndoAppeal: () -> Unit,
    onAppealReport: (Boolean) -> Unit,
    detail: String = ""
) {
    val now = System.currentTimeMillis()
    val appealed = !b.tool && appealAt != null
    // Amber once their time is up: the 45 days of a request, or the 60 days of an appeal.
    val late = !b.tool && sentAt != null && (
        if (appealAt != null) appealDaysLeft(appealAt, now) < 0 else daysLeft(sentAt, now) < 0
    )
    val markText = if (b.tool) "MARK AS DONE" else "MARK AS SENT"
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp))
            .background(if (reportedAt != null) Color(0xFF0A2630) else Panel)
            .then(if (reportedAt != null) Modifier.border(2.dp, Cyan, RoundedCornerShape(10.dp)) else Modifier)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(b.name, color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                if (removedAt != null) "REMOVED"
                else if (reportedAt != null) "REPORTED"
                else if (noneAt != null) "NOT LISTED"
                else if (pendingAt != null) "PENDING"
                else if (sentAt != null) (
                    if (b.tool) "DONE"
                    else if (appealAt != null) appealDueText(appealAt, now).uppercase()
                    else dueText(sentAt, now).uppercase()
                )
                else if (b.tool) "NOT DONE" else "NOT SENT",
                color = if (removedAt != null || noneAt != null) Green else if (reportedAt != null || pendingAt != null) Cyan else if (sentAt != null) (if (late) Amber else Green) else Dim,
                fontSize = 12.sp, fontFamily = Mono
            )
        }
        if (detail.isNotEmpty()) {
            Text(detail, color = Dim, fontSize = 11.sp, fontFamily = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (b.needsId) NeedsIdNote()
        if (b.tip.isNotEmpty()) Text(b.tip, color = Dim, fontSize = 12.sp)
        if (removedAt != null) {
            Text(
                "Removed: they confirmed it on " + dateText(removedAt) + ". Nothing more to do here.",
                color = Green, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
            )
            RowButton("UNDO REMOVED") { onSetRemoved(false) }
        } else if (noneAt != null) {
            Text(
                "Marked not listed " + dateText(noneAt), color = Green, fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
            if (b.find.isNotEmpty()) RowButton("FIND ME ON THIS SITE") { onFind() }
            RowButton("UNDO NOT LISTED") { onSetNone(false) }
        } else if (sentAt != null) {
            Text(
                if (b.tool) "Done " + dateText(lastAt ?: sentAt) + "."
                else sentLine(sentAt, lastAt, now),
                color = if (late && !appealed) Amber else Green, fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
            if (!b.tool) RowButton("REMOVED: THEY CONFIRMED", primary = true) { onSetRemoved(true) }
            if (!b.tool) PendingBlock(pendingAt, onSetPending)
            if (late && !appealed) {
                ReportBlock(reportedAt, b.email.isNotEmpty(), onReport, onFinal, onSetReported)
            }
            if (b.find.isNotEmpty()) RowButton("FIND ME ON THIS SITE") { onFind() }
            if (b.optOut.isNotEmpty()) {
                RowButtonPair(
                    if (b.tool) "OPEN AGAIN" else "OPT-OUT AGAIN", { if (b.browser) onBrowser() else onOptOut() },
                    "NOT LISTED", { onSetNone(true) }
                )
                if (b.email.isNotEmpty()) RowButton("EMAIL AGAIN") { onEmail() }
            } else if (b.email.isNotEmpty()) {
                RowButtonPair("EMAIL AGAIN", onEmail, "NOT LISTED", { onSetNone(true) })
            } else {
                RowButton("NOT LISTED") { onSetNone(true) }
            }
            if (!b.tool) AppealBlock(appealAt, now, onNoId, onAppeal, onUndoAppeal, onAppealReport)
        } else {
            if (b.find.isNotEmpty()) RowButton("FIND ME ON THIS SITE", primary = true) { onFind() }
            if (b.optOut.isNotEmpty()) {
                if (!b.browser) RowButton("START OPT-OUT", primary = b.find.isEmpty()) { onOptOut() }
                RowButton(
                    if (b.browser) "OPEN OPT-OUT IN BROWSER" else "OPT OUT IN BROWSER",
                    primary = b.browser && b.find.isEmpty()
                ) { onBrowser() }
            }
            if (b.email.isNotEmpty()) {
                RowButton("SEND EMAIL REQUEST", primary = b.optOut.isEmpty()) { onEmail() }
            }
            RowButtonPair(markText, onMarkSent, "NOT LISTED", { onSetNone(true) })
            if (!b.tool) RowButton("REMOVED: THEY CONFIRMED") { onSetRemoved(true) }
        }
    }
}

// Opens the phone's own Ads settings, where the advertising ID is shown and can be copied.
@Composable
fun AdsSettingsButton() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    RowButton("OPEN ADS SETTINGS") {
        try {
            ctx.startActivity(
                android.content.Intent("com.google.android.gms.settings.ADS_PRIVACY")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            try {
                ctx.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_PRIVACY_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e2: Exception) {
            }
        }
    }
}

// Shown on companies that match requests only by advertising ID.
@Composable
fun NeedsIdNote() {
    Text(
        "This company finds you only by your phone advertising ID, not your name. " +
            "Copy the ID from Ads settings and send it with your request. " +
            "Do not delete or reset the ID until they answer, or they cannot match you.",
        color = Amber, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
    )
    AdsSettingsButton()
}
