package com.sleetweather.app.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.sleetweather.app.R
import com.sleetweather.app.issueMail
import com.sleetweather.core.designsystem.PixelWeatherPalette

/** For a phone without a mail app: the address, the subject and the text of a report, to be copied and sent from elsewhere. */
@Composable
internal fun IssueMailSheet(visible: Boolean, pixelSizePx: Float, tintAmount: Float, onDismiss: () -> Unit) {
    PageSheet(
        visible = visible,
        title = stringResource(R.string.footer_report_issue_title),
        pixelSizePx = pixelSizePx,
        tintAmount = tintAmount,
        isCovered = false,
        onDismiss = onDismiss
    ) {
        item { Box(Modifier.padding(bottom = 14.dp)) { Footnote(stringResource(R.string.issue_no_mail)) } }
        item {
            val context = LocalContext.current
            val mail = remember(context) { context.issueMail() }
            DetailCard(padding = 0.dp, margin = 12.dp) {
                CopyRow(stringResource(R.string.issue_to), mail.address)
                RowRule()
                CopyRow(stringResource(R.string.issue_subject), mail.subject)
                RowRule()
                CopyRow(stringResource(R.string.issue_message), mail.body)
            }
        }
    }
}

/** Copies its [text] on a tap. Android itself says that something was copied. */
@Composable
private fun CopyRow(label: String, text: String) {
    val context = LocalContext.current
    val copy = stringResource(R.string.issue_copy)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = copy) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
            }
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = label, style = SheetText.note)
            Text(text = text.trimEnd(), style = SheetText.row)
        }
        Spacer(Modifier.width(12.dp))
        Text(text = copy, style = SheetText.note.copy(color = PixelWeatherPalette.TextPrimary))
    }
}
