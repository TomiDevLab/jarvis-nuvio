package com.nuvio.tv.modules

import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

private val Bg = Color(0xFF020A18)
private val Card = Color(0xFF0A1E38)
private val Cyan = Color(0xFF00E5FF)
private val Gold = Color(0xFFFFC107)

/**
 * "Aplikácie" hub: tiles for every enabled module from [AppModuleRegistry],
 * plus management (enable/disable, reorder, show upcoming). New modules
 * appear here automatically once registered.
 */
@Composable
fun AppsHubScreen(onNavigate: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember { AppModuleStore(context) }
    var refresh by remember { mutableStateOf(0) }
    var managing by remember { mutableStateOf(false) }
    var webModule by remember { mutableStateOf<AppModule?>(null) }

    val ordered = remember(refresh) { store.ordered() }
    val showUpcoming = remember(refresh) { store.showUpcoming() }
    val visible = ordered.filter {
        store.isEnabled(it) && (it.kind != ModuleKind.COMING_SOON || showUpcoming)
    }

    webModule?.let { module ->
        Column(Modifier.fillMaxSize().background(Bg)) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "‹ " + stringResource(R.string.nav_apps),
                    color = Cyan, fontSize = 18.sp,
                    modifier = Modifier.clickable { webModule = null }.padding(8.dp)
                )
                Text(stringResource(module.nameRes), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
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
        return
    }

    Column(
        Modifier.fillMaxSize().background(Bg).padding(24.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.nav_apps), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(if (managing) R.string.module_done else R.string.module_manage),
                color = Cyan, fontSize = 17.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Card)
                    .clickable { managing = !managing }.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.module_hub_desc), color = Color(0xFFB0C4DE), fontSize = 15.sp)
        Spacer(Modifier.height(20.dp))

        if (!managing) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 180.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.height((visible.size.coerceAtLeast(1) * 90).dp)
            ) {
                items(visible) { module ->
                    Column(
                        Modifier.clip(RoundedCornerShape(18.dp)).background(Card)
                            .clickable {
                                when (module.kind) {
                                    ModuleKind.NATIVE -> module.route?.let(onNavigate)
                                    ModuleKind.WEB -> webModule = module
                                    ModuleKind.EXTERNAL_APP -> {
                                        val launch = module.packageName?.let {
                                            context.packageManager.getLaunchIntentForPackage(it)
                                        }
                                        if (launch != null) context.startActivity(launch)
                                        else module.packageName?.let {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$it"))
                                            )
                                        }
                                    }
                                    ModuleKind.COMING_SOON -> Unit
                                }
                            }
                            .padding(20.dp)
                    ) {
                        Text(module.icon, fontSize = 34.sp)
                        Spacer(Modifier.height(10.dp))
                        Text(stringResource(module.nameRes), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(
                                if (module.kind == ModuleKind.COMING_SOON) R.string.module_coming_soon
                                else module.descriptionRes
                            ),
                            color = if (module.kind == ModuleKind.COMING_SOON) Gold else Color(0xFFB0C4DE),
                            fontSize = 14.sp
                        )
                    }
                }
            }
        } else {
            ordered.forEach { module ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp)).background(Card).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(module.icon, fontSize = 24.sp)
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(module.nameRes), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(module.descriptionRes), color = Color(0xFFB0C4DE), fontSize = 13.sp)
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
}
