package com.nuvio.tv.modules

import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nuvio.tv.R

private val Bg = Color(0xFF0D0D0D)
private val Card = Color(0xFF121316)
private val Cyan = Color.White // Nuviofy accent
private val Gold = Color(0xFFFFC107)
private val Muted = Color(0xFFA3A19C)

@Composable
fun AppModule.displayName(): String = customName ?: stringResource(nameRes)

/**
 * Settings → Aplikácie: manage added apps (enable/disable, menu order,
 * show upcoming). There is no "Aplikácie" submenu — every enabled added
 * app appears directly in the main menu under its exact name.
 */
@Composable
fun AppsManagementScreen() {
    val context = LocalContext.current
    val store = remember { AppModuleStore(context) }
    var refresh by remember { mutableStateOf(0) }
    val ordered = remember(refresh) { store.ordered() }
    val showUpcoming = remember(refresh) { store.showUpcoming() }

    Column(
        Modifier.fillMaxSize().background(Bg).padding(24.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text(stringResource(R.string.nav_apps), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.module_hub_desc), color = Muted, fontSize = 15.sp)
        Spacer(Modifier.height(20.dp))
        ordered.forEach { module ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp)).background(Card).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(module.icon, fontSize = 24.sp)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(module.displayName(), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(module.descriptionRes), color = Muted, fontSize = 13.sp)
                }
                Text("↑", color = Cyan, fontSize = 22.sp,
                    modifier = Modifier.clickable { store.move(module, -1); refresh++ }.padding(10.dp))
                Text("↓", color = Cyan, fontSize = 22.sp,
                    modifier = Modifier.clickable { store.move(module, 1); refresh++ }.padding(10.dp))
                Switch(
                    checked = store.isEnabled(module),
                    onCheckedChange = { store.setEnabled(module, it); refresh++ }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.module_show_upcoming),
                color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f)
            )
            Switch(checked = showUpcoming, onCheckedChange = { store.setShowUpcoming(it); refresh++ })
        }
    }
}

/**
 * Opens one added app INSIDE Nuvio Jarvis, directly from the main menu.
 * Back returns to the previous screen/menu.
 */
@Composable
fun ModuleHostScreen(moduleId: String, onNavigate: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val module = AppModuleRegistry.byId(moduleId)
    if (module == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    when (module.kind) {
        ModuleKind.NATIVE -> LaunchedEffect(module.id) {
            module.route?.let(onNavigate) ?: onBack()
        }
        ModuleKind.NATIVE_ACTIVITY -> LaunchedEffect(module.id) {
            module.activityClass?.let { cls ->
                runCatching {
                    context.startActivity(Intent().setClassName(context, cls))
                }
            }
            onBack()
        }
        ModuleKind.WEB -> Column(Modifier.fillMaxSize().background(Bg)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("‹", color = Cyan, fontSize = 26.sp,
                    modifier = Modifier.clickable { onBack() }.padding(horizontal = 10.dp))
                Text(module.displayName(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewClient = WebViewClient()
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        module.webUrl?.let { loadUrl(it) }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        ModuleKind.EXTERNAL_APP -> {
            LaunchedEffect(module.id) {
                val launch = module.packageName?.let {
                    context.packageManager.getLaunchIntentForPackage(it)
                }
                if (launch != null) context.startActivity(launch)
                else module.packageName?.let {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$it")))
                    }
                }
                onBack()
            }
        }
        ModuleKind.COMING_SOON -> Column(
            Modifier.fillMaxSize().background(Bg).padding(24.dp)
        ) {
            Text("‹", color = Cyan, fontSize = 26.sp,
                modifier = Modifier.clickable { onBack() }.padding(horizontal = 10.dp))
            Spacer(Modifier.height(24.dp))
            Text(module.icon, fontSize = 44.sp)
            Spacer(Modifier.height(12.dp))
            Text(module.displayName(), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.module_coming_soon), color = Gold, fontSize = 18.sp)
            Text(stringResource(module.descriptionRes), color = Muted, fontSize = 15.sp)
        }
    }
}
