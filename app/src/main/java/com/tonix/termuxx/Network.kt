package com.tonix.termuxx

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import java.net.Inet4Address
import java.net.NetworkInterface
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class NetInfo(
    val connected: Boolean, val ssid: String, val ip: String, val gw: String,
    val dns: String, val iface: String, val rssi: Int, val freq: Int
)

@Suppress("DEPRECATION")
fun readNet(ctx: Context): NetInfo {
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    val net = cm.activeNetwork
    val lp = net?.let { cm.getLinkProperties(it) }
    val caps = net?.let { cm.getNetworkCapabilities(it) }
    val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    val wi = if (wifi) wm.connectionInfo else null
    val ip = lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress ?: "-"
    val gw = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress ?: "-"
    val dns = lp?.dnsServers?.mapNotNull { it.hostAddress }?.joinToString(", ") ?: "-"
    var ssid = wi?.ssid?.trim('"') ?: "-"
    if (ssid == "<unknown ssid>") ssid = "(allow location to read SSID)"
    return NetInfo(net != null, ssid, ip, gw, dns, lp?.interfaceName ?: "-", wi?.rssi ?: 0, wi?.frequency ?: 0)
}

fun subnetOf(ip: String): String = if (ip.count { it == '.' } == 3) ip.substringBeforeLast('.') + ".0/24" else "192.168.1.0/24"

private fun band(f: Int) = when {
    f in 2400..2500 -> "2.4 GHz"
    f in 4900..5900 -> "5 GHz"
    f > 5900 -> "6 GHz"
    else -> "-"
}

private fun bars(r: Int) = when {
    r == 0 -> "-"
    r > -55 -> "excellent"
    r > -67 -> "good"
    r > -78 -> "fair"
    else -> "weak"
}

private val vendors = mapOf(
    0x0bda to "Realtek", 0x148f to "Ralink / MediaTek", 0x0cf3 to "Qualcomm Atheros", 0x0e8d to "MediaTek",
    0x2357 to "TP-Link", 0x0846 to "Netgear", 0x7392 to "Edimax", 0x2001 to "D-Link", 0x0b05 to "ASUS"
)

@Composable
fun Row2(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, color = C.muted, fontSize = 12.sp, modifier = Modifier.width(96.dp))
        Text(v, color = C.white, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun WifiScreen(state: AppState) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(3000); tick++ } }
    DisposableEffect(Unit) {
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { tick++ } }
        val f = IntentFilter().apply { addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED); addAction(UsbManager.ACTION_USB_DEVICE_DETACHED) }
        ctx.registerReceiver(r, f)
        onDispose { try { ctx.unregisterReceiver(r) } catch (_: Exception) {} }
    }
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val info = remember(tick, granted) { readNet(ctx) }
    val ifaces = remember(tick) {
        try {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp }.map { n ->
                n.name + "  " + n.inetAddresses.toList().mapNotNull { it.hostAddress?.substringBefore('%') }.joinToString(", ")
            }
        } catch (e: Exception) { emptyList() }
    }
    val um = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
    val usb = remember(tick) { um.deviceList.values.toList() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton("Refresh", icon = Icons.Filled.Refresh, filled = true) { tick++ }
            HudButton("Graph", icon = Icons.Filled.Hub) { state.go(Screen.Graph) }
            HudButton("Scan LAN", icon = Icons.Filled.Search) {
                state.runInTerminal("nmap -sV --top-ports 20 ${subnetOf(info.ip)}")
            }
        }
        HudCard(Modifier.fillMaxWidth()) {
            Sect("Wireless")
            Row2("Status", if (info.connected) "connected" else "offline")
            Row2("SSID", info.ssid)
            Row2("Band", band(info.freq) + if (info.freq > 0) " (${info.freq} MHz)" else "")
            Row2("Signal", if (info.rssi != 0) "${info.rssi} dBm (${bars(info.rssi)})" else "-")
            Row2("IP", info.ip)
            Row2("Gateway", info.gw)
            Row2("DNS", info.dns)
            Row2("Interface", info.iface)
            if (!granted) {
                Spacer(Modifier.height(8.dp))
                Text("Android hides the Wi-Fi name unless location permission is granted.", color = C.muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                HudButton("Grant location") { launcher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
            }
        }
        HudCard(Modifier.fillMaxWidth()) {
            Sect("Interfaces")
            if (ifaces.isEmpty()) Text("none up", color = C.muted)
            ifaces.forEach { Text(it, color = C.white, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
        }
        HudCard(Modifier.fillMaxWidth()) {
            Sect("USB adapters")
            if (usb.isEmpty()) Text("No USB device attached. Plug an adapter in through USB OTG.", color = C.muted, fontSize = 13.sp)
            usb.forEach { d ->
                val vend = vendors[d.vendorId]
                Text(d.productName ?: "USB device", color = C.white, fontWeight = FontWeight.Bold)
                Text(
                    "%04x:%04x".format(d.vendorId, d.productId) + "  " + (vend ?: "unknown vendor") +
                        "  class ${d.deviceClass}  " + (if (um.hasPermission(d)) "permission OK" else "no permission"),
                    color = C.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace
                )
                if (!um.hasPermission(d)) {
                    Spacer(Modifier.height(4.dp))
                    HudButton("Allow access") {
                        val pi = PendingIntent.getBroadcast(
                            ctx, 0, Intent("com.tonix.termuxx.USB_PERM").setPackage(ctx.packageName), PendingIntent.FLAG_MUTABLE
                        )
                        um.requestPermission(d, pi)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            val s = state.settings
            SwitchRow("External adapter mode", "Show adapter workflow hints while an adapter is attached", s.usbMode.value) { s.usbMode.set(it) }
            if (s.usbMode.value) {
                Text(
                    if (usb.isEmpty()) "Adapter mode armed, waiting for a device."
                    else "Adapter detected. Monitor mode and packet injection need a rooted phone with a kernel driver for that chipset. Stock Android only exposes the device over USB, it does not bring up a wlan interface.",
                    color = C.amber, fontSize = 12.sp
                )
            }
        }
    }
}
