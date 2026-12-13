package com.nuvio.tv.ui.screens.addon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.jarvis.addons.JarvisAddonUrl
import com.nuvio.tv.jarvis.addons.KnownAddon
import com.nuvio.tv.jarvis.addons.KnownAddons
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * "Známe addony" catalog under the manual manifest-URL install field.
 *
 * One tap installs addons with a public manifest through the same flow as
 * a pasted URL. Addons whose manifest is personal (own debrid/config) or
 * self-hosted (Nokturno/Luna) open their official configure page instead —
 * the user then pastes their own manifest URL above, so no account, key or
 * content is ever bundled. Already-installed addons are marked and inert.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun KnownAddonsSection(
    installedBaseUrls: List<String>,
    isInstalling: Boolean,
    onInstall: (String) -> Unit,
    onOpenConfigure: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        Text(
            text = "Známe addony",
            style = MaterialTheme.typography.titleLarge.copy(
                textDirection = TextDirection.Content
            ),
            color = NuvioTheme.colors.TextPrimary
        )
        Text(
            text = "Zapni si len to, čo chceš. Addony s verejným manifestom sa " +
                "nainštalujú jedným ťuknutím. Kde treba vlastný účet/konfiguráciu " +
                "alebo vlastný server (Nokturno, Luna), otvorí sa oficiálna stránka " +
                "a svoj manifest odkaz potom vlož vyššie — žiadne účty ani obsah " +
                "sa nepribaľujú.",
            style = MaterialTheme.typography.bodyMedium.copy(
                textDirection = TextDirection.Content
            ),
            color = NuvioTheme.colors.TextSecondary
        )
        KnownAddons.all.forEach { addon ->
            val installed = addon.manifestUrl?.let { manifest ->
                installedBaseUrls.any { JarvisAddonUrl.sameAddon(it, manifest) }
            } == true
            KnownAddonRow(
                addon = addon,
                installed = installed,
                enabled = !isInstalling && !installed,
                onClick = {
                    val manifest = addon.manifestUrl
                    if (manifest != null) onInstall(manifest) else onOpenConfigure(addon.configureUrl)
                }
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun KnownAddonRow(
    addon: KnownAddon,
    installed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = { if (enabled) onClick() },
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .semantics { role = Role.Button },
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = NuvioTheme.colors.FocusBackground
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(18.dp)
            )
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(18.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = addon.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        textDirection = TextDirection.Content
                    ),
                    color = NuvioTheme.colors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))
                Text(
                    text = when {
                        installed -> "Nainštalované"
                        addon.manifestUrl != null -> "Nainštalovať"
                        else -> "Nastaviť na webe"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(
                        textDirection = TextDirection.Content
                    ),
                    color = if (isFocused || installed) {
                        NuvioTheme.colors.Secondary
                    } else {
                        NuvioTheme.colors.TextSecondary
                    }
                )
            }
            Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
            Text(
                text = addon.descriptionSk,
                style = MaterialTheme.typography.bodyMedium.copy(
                    textDirection = TextDirection.Content
                ),
                color = NuvioTheme.colors.TextSecondary
            )
            Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
            Text(
                text = (if (addon.loginNeeded) "Prihlásenie: " else "") + addon.loginNoteSk,
                style = MaterialTheme.typography.bodySmall.copy(
                    textDirection = TextDirection.Content
                ),
                color = NuvioTheme.colors.TextTertiary
            )
        }
    }
}
