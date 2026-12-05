package io.github.itsmelissadev.swiftsense.feature.appmanager

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.itsmelissadev.swiftsense.R
import io.github.itsmelissadev.swiftsense.ui.theme.ExpressivePalette

@Composable
fun UadRiskBadge(
    level: UadRemovalLevel,
    modifier: Modifier = Modifier
) {
    if (level == UadRemovalLevel.UNLISTED) return

    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val badgeColors = when (level) {
        UadRemovalLevel.RECOMMENDED -> if (isDarkTheme) ExpressivePalette.GreenDark else ExpressivePalette.GreenLight
        UadRemovalLevel.ADVANCED -> if (isDarkTheme) ExpressivePalette.BlueDark else ExpressivePalette.BlueLight
        UadRemovalLevel.EXPERT -> if (isDarkTheme) ExpressivePalette.OrangeDark else ExpressivePalette.OrangeLight
        UadRemovalLevel.UNSAFE -> if (isDarkTheme) ExpressivePalette.RedDark else ExpressivePalette.RedLight
        UadRemovalLevel.UNLISTED -> return
    }

    val labelRes = when (level) {
        UadRemovalLevel.RECOMMENDED -> R.string.uad_risk_recommended
        UadRemovalLevel.ADVANCED -> R.string.uad_risk_advanced
        UadRemovalLevel.EXPERT -> R.string.uad_risk_expert
        UadRemovalLevel.UNSAFE -> R.string.uad_risk_unsafe
        UadRemovalLevel.UNLISTED -> return
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = badgeColors.container,
        modifier = modifier
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = badgeColors.content,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
