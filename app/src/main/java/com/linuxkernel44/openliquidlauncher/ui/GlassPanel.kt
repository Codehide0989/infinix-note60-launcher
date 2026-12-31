package com.linuxkernel44.openliquidlauncher.ui

import android.app.ActivityOptions
import android.app.Notification
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.service.notification.StatusBarNotification
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.linuxkernel44.openliquidlauncher.service.BadgeListenerService
import kotlinx.coroutines.delay

private val shape = RoundedCornerShape(26.dp)

private fun StatusBarNotification.title() =
    notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: packageName
private fun StatusBarNotification.body() =
    notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

private fun open(sbn: StatusBarNotification) {
    val intent = sbn.notification.contentIntent ?: return
    runCatching {
        if (Build.VERSION.SDK_INT >= 34) {
            val o = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            intent.send(o.toBundle())
        } else intent.send()
        if (sbn.notification.flags and Notification.FLAG_AUTO_CANCEL != 0) BadgeListenerService.dismiss(sbn.key)
    }
}

private fun Context.launch(action: String) {
    runCatching { startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
private fun Card(backdrop: Backdrop, style: GlassStyle, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .liquidGlass(backdrop, style, shape, surfaceAlpha = style.surfaceAlpha + 0.1f)
            .clickable(onClick = onClick)
            .padding(16.dp),
        content = content,
    )
}

@Composable
fun GlassPanel(backdrop: Backdrop, style: GlassStyle, onClose: () -> Unit) {
    val context = LocalContext.current
    val items by BadgeListenerService.items.collectAsState()
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val camera = remember { context.getSystemService(CameraManager::class.java) }
    val torchId = remember {
        runCatching {
            camera.cameraIdList.firstOrNull {
                camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }
    var torch by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(id: String, on: Boolean) { if (id == torchId) torch = on }
        }
        camera.registerTorchCallback(cb, null)
        onDispose { camera.unregisterTorchCallback(cb) }
    }
    fun volume(dir: Int) = runCatching {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
    }
    fun media(code: Int) {
        audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code))
    }
    fun brightness(step: Int) {
        if (!Settings.System.canWrite(context)) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    android.net.Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        val cr = context.contentResolver
        val now = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (now + step).coerceIn(5, 255))
    }
    BackHandler { onClose() }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null, onClick = onClose)) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(if (torch) "Torch ON" else "Torch", backdrop, style, Modifier.weight(1f)) {
                    torchId?.let { id -> runCatching { camera.setTorchMode(id, !torch) } }
                }
                GlassButton("Internet", backdrop, style, Modifier.weight(1f)) { context.launch(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) }
                GlassButton("Bluetooth", backdrop, style, Modifier.weight(1f)) { context.launch(Settings.ACTION_BLUETOOTH_SETTINGS) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Vol -", backdrop, style, Modifier.weight(1f)) { volume(AudioManager.ADJUST_LOWER) }
                GlassButton("Vol +", backdrop, style, Modifier.weight(1f)) { volume(AudioManager.ADJUST_RAISE) }
                GlassButton("Display", backdrop, style, Modifier.weight(1f)) { context.launch(Settings.ACTION_DISPLAY_SETTINGS) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Bright -", backdrop, style, Modifier.weight(1f)) { brightness(-30) }
                GlassButton("Bright +", backdrop, style, Modifier.weight(1f)) { brightness(30) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Prev", backdrop, style, Modifier.weight(1f)) { media(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
                GlassButton("Play/Pause", backdrop, style, Modifier.weight(1f)) { media(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
                GlassButton("Next", backdrop, style, Modifier.weight(1f)) { media(android.view.KeyEvent.KEYCODE_MEDIA_NEXT) }
            }
            if (!BadgeListenerService.isEnabled(context)) {
                Card(backdrop, style, { context.launch(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }) {
                    GText("Notification access allow karne ke liye tap karo", size = 14f, maxLines = 2)
                }
            } else {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    GText(if (items.isEmpty()) "Koi notification nahi" else "Notifications", size = 18f)
                    GlassButton("Clear all", backdrop, style) { BadgeListenerService.dismissAll() }
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items, key = { it.key }) { n ->
                        Card(backdrop, style, { open(n); onClose() }) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                GText(n.title(), Modifier.weight(1f), size = 15f)
                                if (n.isClearable) GText("✕", Modifier.clickable { BadgeListenerService.dismiss(n.key) }.padding(horizontal = 8.dp), size = 15f)
                            }
                            GText(n.body(), size = 13f, maxLines = 3)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotificationPopup(backdrop: Backdrop, style: GlassStyle, enabled: Boolean) {
    val popup by BadgeListenerService.popup.collectAsState()
    val (n, at) = popup ?: return
    LaunchedEffect(popup) {
        delay(4000)
        BadgeListenerService.clearPopup()
    }
    if (!enabled || System.currentTimeMillis() - at > 5000) return
    // Island style: grows out of a small pill at the top centre.
    val grow = remember(at) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(at) {
        grow.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.65f, stiffness = 380f))
    }
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp).graphicsLayer {
        scaleX = 0.3f + 0.7f * grow.value
        scaleY = 0.4f + 0.6f * grow.value
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
    }) {
        Card(backdrop, style, { open(n); BadgeListenerService.clearPopup() }) {
            GText(n.title(), size = 15f)
            GText(n.body(), size = 13f, maxLines = 2)
        }
    }
}
