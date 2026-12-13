package com.nuvio.tv.ui.components

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R

/**
 * Nuviofy top chrome: one island-glass capsule centered at the top, the
 * selected tab a white pill with dark ink, the rest warm gray.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NuvioTopBar(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Row(
            modifier = Modifier
                .height(44.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(NuvioTheme.colors.Panel.copy(alpha = 0.92f))
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TopBarNavItem(text = stringResource(R.string.nav_home), isSelected = true)
            TopBarNavItem(text = stringResource(R.string.nav_movies), isSelected = false)
            TopBarNavItem(text = stringResource(R.string.nav_series), isSelected = false)
            TopBarNavItem(text = stringResource(R.string.nav_search), isSelected = false)
            TopBarNavItem(text = stringResource(R.string.nav_settings), isSelected = false)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopBarNavItem(
    text: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
        ),
        color = if (isSelected) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextSecondary,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (isSelected) NuvioTheme.colors.Secondary else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}
