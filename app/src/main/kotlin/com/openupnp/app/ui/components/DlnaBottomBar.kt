package com.openupnp.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openupnp.app.R
import com.openupnp.app.ui.state.BottomTab
import com.openupnp.app.ui.theme.LocalDlnaColors

@Composable
fun DlnaBottomBar(
    selectedTab: BottomTab,
    onSelectTab: (BottomTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extendedColors = LocalDlnaColors.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(extendedColors.bottomBarGrad),
    ) {
        HorizontalDivider(
            thickness = 1.dp,
            color = extendedColors.bottomBarBorder,
        )
        // Exactly two centered destinations: "Arquivos" and "Status".
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(top = 10.dp, bottom = 8.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomDestinationItem(
                label = stringResource(R.string.nav_files),
                icon = Icons.Rounded.Folder,
                selected = selectedTab == BottomTab.FILES,
                indicatorBrush = extendedColors.accentGrad,
                selectedIconColor = extendedColors.onAccent,
                selectedLabelColor = extendedColors.textPrimary,
                unselectedColor = extendedColors.textSecondary,
                onClick = { onSelectTab(BottomTab.FILES) },
            )
            BottomDestinationItem(
                label = stringResource(R.string.nav_status),
                icon = Icons.Rounded.Router,
                selected = selectedTab == BottomTab.STATUS,
                indicatorBrush = extendedColors.accentGrad,
                selectedIconColor = extendedColors.onAccent,
                selectedLabelColor = extendedColors.textPrimary,
                unselectedColor = extendedColors.textSecondary,
                onClick = { onSelectTab(BottomTab.STATUS) },
            )
        }
    }
}

@Composable
private fun BottomDestinationItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    indicatorBrush: Brush,
    selectedIconColor: Color,
    selectedLabelColor: Color,
    unselectedColor: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(96.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .width(64.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(50))
                .then(
                    if (selected) {
                        Modifier.background(indicatorBrush)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) selectedIconColor else unselectedColor,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) selectedLabelColor else unselectedColor,
        )
    }
}
