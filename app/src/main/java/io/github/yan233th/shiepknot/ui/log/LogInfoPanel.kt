package io.github.yan233th.shiepknot.ui.log

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.ui.theme.LogPanelColors
import io.github.yan233th.shiepknot.ui.theme.logMonoTextStyle

/**
 * Collapsible Log environment: ~3-line summary, ~18-line detail when expanded.
 */
@Composable
fun LogInfoPanel(
    info: LogEnvironmentInfo.Snapshot,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val muted = LogPanelColors.text.copy(alpha = 0.75f)
    val body = LogPanelColors.text.copy(alpha = 0.9f)
    val shape = RoundedCornerShape(8.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, LogPanelColors.border, shape)
            .clickable { expanded = !expanded }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = stringResource(
                if (expanded) R.string.logs_info_hide else R.string.logs_info_show,
            ),
            style = logMonoTextStyle(LogPanelColors.accent.copy(alpha = 0.95f)),
        )
        Text(
            text = info.summaryText(),
            style = logMonoTextStyle(muted),
            modifier = Modifier.padding(top = 4.dp),
        )
        AnimatedVisibility(visible = expanded) {
            Text(
                text = info.detailText(),
                style = logMonoTextStyle(body),
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
