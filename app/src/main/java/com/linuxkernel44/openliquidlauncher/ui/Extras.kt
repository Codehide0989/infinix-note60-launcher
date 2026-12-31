package com.linuxkernel44.openliquidlauncher.ui

import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.CancellationSignal
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.kyant.backdrop.Backdrop
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

object HiddenApps {
    private var state: MutableStateFlow<Set<String>>? = null
    private fun prefs(c: Context) = c.getSharedPreferences("hidden", Context.MODE_PRIVATE)
    fun flow(c: Context) = state ?: MutableStateFlow(prefs(c).getStringSet("ids", emptySet())!!.toSet()).also { state = it }
    fun set(c: Context, id: String, hide: Boolean) {
        val f = flow(c)
        f.value = if (hide) f.value + id else f.value - id
        prefs(c).edit().putStringSet("ids", f.value).apply()
    }
}

private fun export(c: Context, uri: Uri) {
    val settings = JSONObject()
    c.getSharedPreferences("settings", Context.MODE_PRIVATE).all.forEach { (k, v) ->
        val type = when (v) { is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is String -> "s"; else -> null }
        if (type != null) settings.put(k, JSONArray().put(type).put(v.toString()))
    }
    val layout = File(c.filesDir, "layout.json")
    val json = JSONObject()
        .put("settings", settings)
        .put("layout", if (layout.exists()) layout.readText() else "")
        .put("hidden", JSONArray(HiddenApps.flow(c).value.toList()))
    c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toString().toByteArray()) }
}

private fun restore(c: Context, uri: Uri) {
    val json = JSONObject(c.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
    val settings = json.getJSONObject("settings")
    val layout = json.getString("layout")
    val hidden = json.getJSONArray("hidden")
    val e = c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear()
    settings.keys().forEach { k ->
        val a = settings.getJSONArray(k)
        val v = a.getString(1)
        when (a.getString(0)) {
            "b" -> e.putBoolean(k, v.toBoolean())
            "i" -> e.putInt(k, v.toInt())
            "l" -> e.putLong(k, v.toLong())
            "f" -> e.putFloat(k, v.toFloat())
            else -> e.putString(k, v)
        }
    }
    e.commit()
    if (layout.isNotEmpty()) File(c.filesDir, "layout.json").writeText(layout)
    c.getSharedPreferences("hidden", Context.MODE_PRIVATE).edit()
        .putStringSet("ids", (0 until hidden.length()).map { hidden.getString(it) }.toSet()).commit()
    // Restart so every store reloads from disk.
    android.os.Process.killProcess(android.os.Process.myPid())
}

private fun unlock(c: Context, onOk: () -> Unit) {
    BiometricPrompt.Builder(c)
        .setTitle("Hidden apps")
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
        .build()
        .authenticate(CancellationSignal(), c.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
        })
}

@Composable
internal fun ExtrasSection(state: LauncherState, backdrop: Backdrop, style: GlassStyle) {
    val context = LocalContext.current
    val hidden by HiddenApps.flow(context).collectAsState()
    val apps by state.apps.apps.collectAsState()
    var unlocked by remember { mutableStateOf(false) }
    fun safely(block: () -> Unit) = runCatching(block).onFailure {
        Toast.makeText(context, "Failed: ${it.message}", Toast.LENGTH_LONG).show()
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) safely { export(context, uri) }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) safely { restore(context, uri) }
    }
    Section("Extras", backdrop, style) {
        GlassButton("Backup layout", backdrop, style) { safely { save.launch("glass-backup.json") } }
        GlassButton("Restore backup", backdrop, style) { safely { load.launch(arrayOf("*/*")) } }
        if (!unlocked) GlassButton("Hidden apps (unlock)", backdrop, style) { safely { unlock(context) { unlocked = true } } }
        else {
            GText(if (hidden.isEmpty()) "Koi hidden app nahi" else "Unhide karne ke liye tap karo", size = 13f)
            apps.filter { it.id in hidden }.forEach { app ->
                key(app.id) { GlassButton(app.label, backdrop, style) { HiddenApps.set(context, app.id, false) } }
            }
        }
    }
}
