package io.github.debugjeff.deaddrop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.AccentViolet
import io.github.debugjeff.deaddrop.ui.theme.GlassCard
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary

enum class MainTab(val label: String, val icon: ImageVector) {
    Notes("Notes", Icons.Rounded.Description),
    Devices("Devices", Icons.Rounded.Bluetooth),
    Settings("Settings", Icons.Rounded.Settings),
}

/**
 * Floating frosted-glass bottom dock matching DeadDrop's obsidian/emerald
 * theme, paired with a quick-compose button when on the Notes tab.
 */
@Composable
fun BottomDock(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onNewNote: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassCard(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(28.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val tint = if (selected) AccentBlue else TextSecondary
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) AccentBlue.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) TextPrimary else TextSecondary,
                        )
                    }
                }
            }
        }

        if (onNewNote != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(AccentBlue, AccentViolet)))
                    .clickable(onClick = onNewNote),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "New note",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}
