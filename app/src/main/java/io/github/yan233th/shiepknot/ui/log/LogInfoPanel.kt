package io.github.yan233th.shiepknot.ui.log

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.ui.theme.LogPanelColors
import io.github.yan233th.shiepknot.ui.theme.logMonoTextStyle

/** Static environment snapshot shown before the session log. */
@Composable
internal fun LogInfoPanel(
    info: LogEnvironmentInfo,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, LogPanelColors.border, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = stringResource(R.string.logs_info_title),
            style = logMonoTextStyle(LogPanelColors.accent.copy(alpha = 0.95f)),
        )
        Text(
            text = info.displayText(),
            style = logMonoTextStyle(LogPanelColors.text.copy(alpha = 0.9f)),
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private fun LogEnvironmentInfo.displayText(): String = buildString {
    appendLine("Version  $version")
    appendLine("Device   $device")
    appendLine("Network  $network")
    appendLine("DNS      $dns")
    append("Typeface $typeface")
}
