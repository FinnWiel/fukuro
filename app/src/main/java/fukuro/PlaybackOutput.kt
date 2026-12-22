package fukuro

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.mediarouter.app.SystemOutputSwitcherDialogController
import androidx.mediarouter.app.MediaRouteChooserDialog
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.framework.CastContext
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.guava.await
import android.os.Bundle

/**
 * The currently selected media route, kept live for as long as it is composed.
 * Both the plain icon button and the labelled row read from this.
 */
@Composable
private fun rememberSelectedRoute(): MediaRouter.RouteInfo {
    val context = LocalContext.current
    val router = remember(context) { MediaRouter.getInstance(context) }
    var route by remember(router) { mutableStateOf(router.selectedRoute) }

    DisposableEffect(router) {
        val callback = object : MediaRouter.Callback() {
            override fun onRouteSelected(router: MediaRouter, selected: MediaRouter.RouteInfo, reason: Int) {
                route = selected
            }

            override fun onRouteUnselected(router: MediaRouter, selected: MediaRouter.RouteInfo, reason: Int) {
                route = router.selectedRoute
            }

            override fun onRouteChanged(router: MediaRouter, changed: MediaRouter.RouteInfo) {
                if (changed.isSelected) route = changed
            }
        }
        router.addCallback(
            MediaRouteSelector.EMPTY,
            callback,
            MediaRouter.CALLBACK_FLAG_UNFILTERED_EVENTS,
        )
        route = router.selectedRoute
        onDispose { router.removeCallback(callback) }
    }
    return route
}

private fun openDlnaPicker(context: android.content.Context, controller: MediaController?, scope: CoroutineScope) {
    if (controller == null) return
    val progress = android.app.AlertDialog.Builder(context)
        .setMessage("Searching for DLNA devices on Wi-Fi…")
        .setNegativeButton("Cancel", null).show()
    val job = scope.launch {
        val devices = runCatching { DlnaTransport.discover(context) }.getOrDefault(emptyList())
        if (!progress.isShowing) return@launch
        progress.dismiss()
        if (devices.isEmpty()) {
            android.app.AlertDialog.Builder(context)
                .setMessage("No DLNA devices found. Check that the phone and speaker share the same network.")
                .setPositiveButton("OK", null).show()
            return@launch
        }
        android.app.AlertDialog.Builder(context).setTitle("DLNA devices")
            .setItems(devices.map { it.name }.toTypedArray()) { _, index ->
                val device = devices[index]
                scope.launch {
                    val result = runCatching {
                        controller.sendCustomCommand(
                            SessionCommand(PlayerService.CMD_DLNA_CONNECT, Bundle.EMPTY),
                            Bundle().apply {
                                putString("name", device.name)
                                putString("url", device.controlUrl)
                                putString("type", device.serviceType)
                            },
                        ).await()
                    }.getOrNull()
                    if (result?.resultCode != SessionResult.RESULT_SUCCESS) {
                        android.widget.Toast.makeText(context, "Could not connect to DLNA device", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }.setNegativeButton("Cancel", null).show()
    }
    progress.setOnDismissListener { job.cancel() }
}

private fun openOutputPicker(
    context: android.content.Context, controller: MediaController?, scope: CoroutineScope,
) {
    val dlna = DlnaOutput.selected.value
    if (dlna != null) {
        android.app.AlertDialog.Builder(context).setTitle(dlna.name)
            .setMessage("Disconnect DLNA and return to device audio?")
            .setPositiveButton("Disconnect") { _, _ ->
                controller?.sendCustomCommand(SessionCommand(PlayerService.CMD_DLNA_DISCONNECT, Bundle.EMPTY), Bundle.EMPTY)
            }.setNegativeButton("Cancel", null).show()
        return
    }
    val cast = runCatching { CastContext.getSharedInstance(context) }.getOrNull()
    fun openDeviceOutput() {
        if (!SystemOutputSwitcherDialogController.showDialog(context)) {
            runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        }
    }
    val connected = cast?.sessionManager?.currentCastSession?.isConnected == true
    val options = if (connected) arrayOf("Disconnect Google Cast", "Device audio output")
        else arrayOf("Google Cast (Wi-Fi)", "Device audio output", "DLNA speaker (Wi-Fi)")
    android.app.AlertDialog.Builder(context)
        .setTitle("Audio output")
        .setItems(options) { _, index ->
            if (index == 2) openDlnaPicker(context, controller, scope)
            else if (index == 1) openDeviceOutput()
            else if (connected) cast?.sessionManager?.endCurrentSession(true)
            else runCatching {
                MediaRouteChooserDialog(context, R.style.FukuroCastDialogTheme).apply {
                    setRouteSelector(requireNotNull(cast?.mergedSelector))
                    show()
                }
            }.onFailure {
                android.widget.Toast.makeText(context, "Google Cast is unavailable", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        .setNegativeButton("Cancel", null)
        .show()
}

private fun routeIsRemote(route: MediaRouter.RouteInfo): Boolean =
    !route.isDefault && route.deviceType != MediaRouter.RouteInfo.DEVICE_TYPE_SMARTPHONE

// Bluetooth devices often arrive as generic A2DP routes, so their advertised name is the
// only device-type signal available to the app. Keep these lists broad, but conservative enough
// that common headphone and speaker model names do not get confused with one another.
private val CAR_ROUTE_KEYWORDS = listOf(
    "car", "radio", "stereo", "automotive", "vehicle", "head unit", "infotainment",
    "carplay", "android auto", "receiver", "bt-radio",
)
private val SPEAKER_ROUTE_KEYWORDS = listOf(
    "speaker", "soundbar", "homepod", "sonos", "nest audio", "google home", "home mini",
    "echo", "alexa", "soundlink", "flip", "charge", "ue boom", "megaboom",
    "roam", "move", "revolve", "beosound",
)
private val HEADPHONE_ROUTE_KEYWORDS = listOf(
    "headphone", "headset", "earbud", "earphone", "airpods", "buds", "freebuds", "linkbuds",
    "quietcomfort", "qc35", "qc45", "qc ultra", "momentum", "wh-", "wf-",
)

/** Opens Android's media-output picker, equivalent to Spotify's "Listening on" action. */
@Composable
fun PlaybackOutputButton(
    tint: Color,
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp,
    controller: MediaController? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dlna by DlnaOutput.selected.collectAsState()
    val route = rememberSelectedRoute()

    IconButton(
        onClick = { openOutputPicker(context, controller, scope) },
        modifier = modifier,
    ) {
        Icon(
            if (dlna != null) Icons.Rounded.Speaker else playbackOutputIcon(route),
            contentDescription = "Listening on ${dlna?.name ?: route.name}",
            modifier = Modifier.size(iconSize),
            tint = if (dlna != null || routeIsRemote(route)) Fukuro.colors.accent else tint,
        )
    }
}

/**
 * The same action with the output named next to it: the icon followed by the device
 * audio is playing on. Used under the transport, where there is room for the name
 * the bare icon has to leave implicit.
 */
@Composable
fun PlaybackOutputLabel(
    tint: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
    iconSize: Dp = 20.dp,
    controller: MediaController? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dlna by DlnaOutput.selected.collectAsState()
    val route = rememberSelectedRoute()
    val remote = dlna != null || routeIsRemote(route)
    val color = if (remote) Fukuro.colors.accent else labelColor

    Row(
        modifier
            .clickable { openOutputPicker(context, controller, scope) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            if (dlna != null) Icons.Rounded.Speaker else playbackOutputIcon(route),
            // the label names the device; the icon carries the action
            contentDescription = "Listening on ${dlna?.name ?: route.name}. Change output",
            modifier = Modifier.size(iconSize),
            tint = if (remote) Fukuro.colors.accent else tint,
        )
        Text(
            dlna?.name ?: route.name.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun playbackOutputIcon(route: MediaRouter.RouteInfo): ImageVector {
    if (route.isDefault || route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_SMARTPHONE) {
        return Icons.Rounded.Smartphone
    }

    return when (route.deviceType) {
        MediaRouter.RouteInfo.DEVICE_TYPE_CAR -> Icons.Rounded.DirectionsCar

        MediaRouter.RouteInfo.DEVICE_TYPE_WIRED_HEADPHONES,
        MediaRouter.RouteInfo.DEVICE_TYPE_WIRED_HEADSET,
        MediaRouter.RouteInfo.DEVICE_TYPE_USB_HEADSET,
        MediaRouter.RouteInfo.DEVICE_TYPE_BLE_HEADSET -> Icons.Rounded.Headphones

        MediaRouter.RouteInfo.DEVICE_TYPE_TV -> Icons.Rounded.Tv
        MediaRouter.RouteInfo.DEVICE_TYPE_COMPUTER -> Icons.Rounded.Computer
        MediaRouter.RouteInfo.DEVICE_TYPE_GROUP -> Icons.Rounded.Cast
        MediaRouter.RouteInfo.DEVICE_TYPE_USB_ACCESSORY,
        MediaRouter.RouteInfo.DEVICE_TYPE_USB_DEVICE -> Icons.Rounded.Usb
        MediaRouter.RouteInfo.DEVICE_TYPE_HEARING_AID -> Icons.Rounded.Hearing

        MediaRouter.RouteInfo.DEVICE_TYPE_REMOTE_SPEAKER,
        MediaRouter.RouteInfo.DEVICE_TYPE_BUILTIN_SPEAKER,
        MediaRouter.RouteInfo.DEVICE_TYPE_AUDIO_VIDEO_RECEIVER -> Icons.Rounded.Speaker

        MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH_A2DP -> {
            val name = listOf(route.name, route.description)
                .joinToString(" ") { it?.toString().orEmpty() }
                .lowercase()
            val normalizedName = name.filter { it.isLetterOrDigit() }
            when {
                // Some car stereos expose only generic A2DP. These words are a fallback for
                // that case; an explicit DEVICE_TYPE_CAR above always takes precedence.
                CAR_ROUTE_KEYWORDS.any(name::contains) ->
                    Icons.Rounded.DirectionsCar
                SPEAKER_ROUTE_KEYWORDS.any(name::contains) ->
                    Icons.Rounded.Speaker
                // Many Bluetooth headphones (including Sony WH/WF models) are reported only
                // as generic A2DP routes, so use their advertised name as a fallback signal.
                HEADPHONE_ROUTE_KEYWORDS.any(name::contains) ||
                    listOf("wh1000", "wf1000", "xm5", "qc35", "qc45").any(normalizedName::contains) ->
                    Icons.Rounded.Headphones
                else -> Icons.Rounded.Bluetooth
            }
        }

        else -> Icons.Rounded.Bluetooth
    }
}
