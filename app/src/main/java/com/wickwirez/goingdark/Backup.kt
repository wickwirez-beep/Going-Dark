package com.wickwirez.goingdark

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// Everything a backup file holds, after it has been opened.
class Restored(
    val profile: Profile,
    val results: Map<String, BrokerResult>,
    val sent: Map<String, Long>,
    val savedAt: Long
)

// One encrypted file with your details, scan results and every mark and date. The password is not stored anywhere:
// lose it and the file cannot be opened.
object Backup {
    private val MAGIC = "GDB1".toByteArray(Charsets.US_ASCII)
    private const val ITERATIONS = 210000
    private const val SALT_SIZE = 16
    private const val IV_SIZE = 12

    private fun keyFor(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }

    fun seal(
        password: String, profile: Profile, results: Map<String, BrokerResult>,
        sent: Map<String, Long>, now: Long
    ): ByteArray {
        val arr = JSONArray()
        for (r in results.values) {
            val ls = JSONArray()
            for (l in r.listings) {
                ls.put(JSONObject().put("url", l.url).put("strong", l.strong).put("text", l.text))
            }
            arr.put(
                JSONObject().put("id", r.brokerId).put("status", r.status.name)
                    .put("at", r.checkedAt).put("listings", ls).put("note", r.note)
            )
        }
        val sentObj = JSONObject()
        for ((k, v) in sent) sentObj.put(k, v)
        val doc = JSONObject()
            .put("app", "goingdark").put("version", 1).put("savedAt", now)
            .put("profile", profile.toJson()).put("results", arr).put("sent", sentObj)
        val random = SecureRandom()
        val salt = ByteArray(SALT_SIZE)
        val iv = ByteArray(IV_SIZE)
        random.nextBytes(salt)
        random.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keyFor(password, salt), GCMParameterSpec(128, iv))
        val body = cipher.doFinal(doc.toString().toByteArray(Charsets.UTF_8))
        return MAGIC + salt + iv + body
    }

    // Returns null when the password is wrong or the file is not a Going Dark backup.
    fun open(password: String, bytes: ByteArray): Restored? {
        val head = MAGIC.size + SALT_SIZE + IV_SIZE
        if (bytes.size <= head + 16) return null
        for (i in MAGIC.indices) if (bytes[i] != MAGIC[i]) return null
        return try {
            val salt = bytes.copyOfRange(MAGIC.size, MAGIC.size + SALT_SIZE)
            val iv = bytes.copyOfRange(MAGIC.size + SALT_SIZE, head)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keyFor(password, salt), GCMParameterSpec(128, iv))
            val text = String(cipher.doFinal(bytes, head, bytes.size - head), Charsets.UTF_8)
            val doc = JSONObject(text)
            if (doc.optString("app") != "goingdark") return null
            val profile = Profile.fromJson(doc.getString("profile"))
            val results = LinkedHashMap<String, BrokerResult>()
            val arr = doc.getJSONArray("results")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val ls = o.getJSONArray("listings")
                val list = ArrayList<Listing>()
                for (j in 0 until ls.length()) {
                    val l = ls.getJSONObject(j)
                    list.add(Listing(l.getString("url"), l.getBoolean("strong"), l.getString("text")))
                }
                val id = o.getString("id")
                results[id] = BrokerResult(
                    id, Status.valueOf(o.getString("status")), o.getLong("at"), list, o.optString("note")
                )
            }
            val sent = LinkedHashMap<String, Long>()
            val so = doc.getJSONObject("sent")
            val keys = so.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                sent[k] = so.getLong(k)
            }
            Restored(profile, results, sent, doc.optLong("savedAt"))
        } catch (e: Exception) {
            null
        }
    }
}

@Composable
fun BackupPanel(
    profile: Profile,
    results: Map<String, BrokerResult>,
    sent: Map<String, Long>,
    onRestore: (Restored) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var ready by remember { mutableStateOf<Restored?>(null) }

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            val pw = pass
            busy = true
            message = "Encrypting..."
            scope.launch {
                val ok = withContext(Dispatchers.Default) {
                    try {
                        val bytes = Backup.seal(pw, profile, results, sent, System.currentTimeMillis())
                        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null
                    } catch (e: Exception) {
                        false
                    }
                }
                busy = false
                message = if (ok) "Backup saved. Keep the password: without it the file cannot be opened."
                else "Could not save the backup. Try again, and pick a folder on this phone."
            }
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val pw = pass
            busy = true
            message = "Opening..."
            scope.launch {
                val opened = withContext(Dispatchers.Default) {
                    try {
                        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        if (bytes == null) null else Backup.open(pw, bytes)
                    } catch (e: Exception) {
                        null
                    }
                }
                busy = false
                if (opened == null) {
                    message = "Could not open it. Wrong password, or this is not a Going Dark backup."
                } else {
                    message = ""
                    ready = opened
                }
            }
        }
    }

    val pending = ready
    if (pending != null) {
        val marks = pending.sent.keys.count { !it.startsWith("timer:") }
        AlertDialog(
            onDismissRequest = { ready = null },
            title = { Text("Replace everything on this phone?", fontFamily = Mono, fontSize = 16.sp) },
            text = {
                Text(
                    "This backup was saved " + dateTimeText(pending.savedAt) + " and holds " + marks +
                        " marks and dates plus " + pending.results.size + " scan results. Restoring replaces " +
                        "your details, scan results and marks on this phone with what is in the backup."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ready = null
                    message = ""
                    Toast.makeText(ctx, "Restored", Toast.LENGTH_SHORT).show()
                    onRestore(pending)
                }) { Text("RESTORE", fontFamily = Mono) }
            },
            dismissButton = {
                TextButton(onClick = { ready = null }) { Text("CANCEL", fontFamily = Mono) }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Text("BACKUP AND RESTORE", color = Cyan, fontSize = 16.sp, fontWeight = FontWeight.Black, fontFamily = Mono)
        Text(
            "Saves your details, scan results and every mark and date into one file, locked with a password you " +
                "choose. Use it to move to a new phone or keep a copy on your computer. The password is not stored " +
                "anywhere. Lose it and the file cannot be opened.",
            color = Dim, fontSize = 13.sp
        )
        OutlinedTextField(
            value = pass, onValueChange = { pass = it }, label = { Text("Backup password (6 or more characters)") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = again, onValueChange = { again = it }, label = { Text("Type it again (saving only)") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { exportPicker.launch("going-dark-backup.gdb") },
            enabled = !busy && pass.length >= 6 && pass == again,
            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(10.dp)
        ) {
            Text("SAVE BACKUP FILE", fontFamily = Mono, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = { importPicker.launch(arrayOf("*/*")) },
            enabled = !busy && pass.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(10.dp)
        ) {
            Text("RESTORE FROM BACKUP FILE", fontFamily = Mono, fontWeight = FontWeight.Bold)
        }
        if (message.isNotEmpty()) {
            Text(message, color = Amber, fontSize = 13.sp)
        }
    }
}
