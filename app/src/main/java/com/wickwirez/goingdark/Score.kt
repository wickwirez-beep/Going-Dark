package com.wickwirez.goingdark

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Confirmed removals older than this are worth checking again, because sites add public records back.
const val RECHECK_DAYS = 90
// A scan older than this gets a nudge.
const val STALE_SCAN_DAYS = 30

class Privacy(
    val score: Int,
    val finished: Int,
    val waiting: Int,
    val notStarted: Int,
    val recheck: Int,
    val scanAgeDays: Int?
)

// Full credit for a row that is finished: they confirmed removal, you are not listed, or a scan found nothing.
// Half credit for a row where you sent a request or filed a complaint and are waiting. No credit for the rest.
fun privacyOf(
    brokers: List<Broker>,
    results: Map<String, BrokerResult>,
    sent: Map<String, Long>,
    now: Long
): Privacy {
    var points = 0.0
    var finished = 0
    var waiting = 0
    var notStarted = 0
    var recheck = 0
    for (b in brokers) {
        val removedAt = sent[removedKey(b.id)]
        val scanClear = b.search.isNotEmpty() && !b.hand && sent[manualKey(b.id)] == null &&
            results[b.id]?.status == Status.CLEAR
        when {
            removedAt != null -> {
                points += 1.0
                finished++
                if (daysBetween(removedAt, now) >= RECHECK_DAYS) recheck++
            }
            sent[noneKey(b.id)] != null || scanClear -> {
                points += 1.0
                finished++
            }
            sent[reportedKey(b.id)] != null || firstSent(sent, b.id) != null -> {
                points += 0.5
                waiting++
            }
            else -> notStarted++
        }
    }
    val total = brokers.size.coerceAtLeast(1)
    val last = results.values.maxOfOrNull { it.checkedAt }
    val age = if (last == null) null else daysBetween(last, now)
    return Privacy(((points / total) * 100.0).toInt().coerceIn(0, 100), finished, waiting, notStarted, recheck, age)
}

@Composable
fun PrivacyPanel(
    brokers: List<Broker>,
    results: Map<String, BrokerResult>,
    sent: Map<String, Long>,
    now: Long
) {
    val p = privacyOf(brokers, results, sent, now)
    val color = if (p.score >= 70) Green else if (p.score >= 35) Amber else Pink
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PRIVACY SCORE", color = Dim, fontSize = 11.sp, fontFamily = Mono, modifier = Modifier.weight(1f))
            Text(p.score.toString() + " / 100", color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = Mono)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Bg)) {
            Box(
                Modifier.fillMaxWidth(p.score / 100f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            p.finished.toString() + " finished, " + p.waiting + " waiting on a company, " + p.notStarted + " not started.",
            color = Ink, fontSize = 12.sp
        )
        if (p.recheck > 0) {
            Text(
                p.recheck.toString() + (if (p.recheck == 1) " confirmed removal is" else " confirmed removals are") +
                    " over " + RECHECK_DAYS + " days old. Sites add public records back, so run a scan and search " +
                    "the form-only ones by hand.",
                color = Amber, fontSize = 12.sp
            )
        }
        val age = p.scanAgeDays
        if (age == null) {
            Text("You have not run a scan yet. Tap RUN SCAN.", color = Amber, fontSize = 12.sp)
        } else if (age >= STALE_SCAN_DAYS) {
            Text("Your last scan was " + age + " days ago. Run another to catch relistings.", color = Amber, fontSize = 12.sp)
        }
        Text(
            "Finished rows count in full, rows you are waiting on count half. Repeat opt-outs every few months.",
            color = Dim, fontSize = 11.sp
        )
    }
}
