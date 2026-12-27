package com.sparkweather.app.detail

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sparkweather.app.R
import com.sparkweather.app.openLink
import com.sparkweather.core.designsystem.PixelTheme
import com.sparkweather.core.designsystem.PixelTinyIcon
import com.sparkweather.core.designsystem.PixelWeatherPalette
import com.sparkweather.core.shaders.PixelLiquidGlassCircleButton

/**
 * Whom Spark owes and under which licenses, opened from Settings. It lies over that sheet, and a
 * license's full text over this one, so that each is only made when it is opened.
 */
@Composable
internal fun LicensesSheet(visible: Boolean, pixelSizePx: Float, tintAmount: Float, onDismiss: () -> Unit) {
    var opened by remember { mutableStateOf<License?>(null) }
    // Both kept while the sheet of the text slides away. The text is only read when somebody asks for it
    var last by remember { mutableStateOf(License.MIT) }
    var paragraphs by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(visible) { if (!visible) opened = null }

    val resources = LocalResources.current
    val open = { license: License ->
        license.text?.let { id ->
            paragraphs = licenseParagraphs(resources.openRawResource(id).bufferedReader().use { it.readText() })
            last = license
            opened = license
        }
        Unit
    }

    PageSheet(
        visible = visible,
        title = stringResource(R.string.settings_licenses),
        pixelSizePx = pixelSizePx,
        tintAmount = tintAmount,
        // Read by nobody while a text lies over it
        isCovered = opened != null,
        onDismiss = onDismiss
    ) {
        credits(open)
    }
    PageSheet(
        visible = visible && opened != null,
        title = last.title,
        pixelSizePx = pixelSizePx,
        tintAmount = tintAmount,
        isCovered = false,
        onDismiss = { opened = null }
    ) {
        items(paragraphs) { paragraph ->
            Text(
                text = paragraph,
                style = SheetText.note.copy(color = PixelWeatherPalette.TextSecondary),
                modifier = Modifier.fillMaxWidth().padding(horizontal = SheetMargin + 4.dp, vertical = 5.dp)
            )
        }
    }
}

/** A sheet with a title, a close button and a list below them. */
@Composable
private fun PageSheet(
    visible: Boolean,
    title: String,
    pixelSizePx: Float,
    tintAmount: Float,
    isCovered: Boolean,
    onDismiss: () -> Unit,
    content: LazyListScope.() -> Unit
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    val sheet = rememberDetailSheetState(onDismiss)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            shown = true
            withFrameNanos { }
            sheet.animateTo(0f)
        } else if (shown) {
            sheet.animateTo(1f) { shown = false }
        }
    }
    if (!shown) return

    DetailSheetShell(state = sheet, interactive = visible, pixelSizePx = pixelSizePx) {
        val layer = rememberGraphicsLayer()
        var origin by remember { mutableStateOf(Offset.Zero) }
        val closeCd = stringResource(R.string.action_close)
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { origin = it.positionInRoot() }
                .then(if (isCovered) Modifier.clearAndSetSemantics { } else Modifier.semantics { paneTitle = title })
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    // Kept as a layer for the close button to refract
                    .drawWithContent {
                        layer.record {
                            drawRect(DetailColors.Sheet)
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(layer)
                    },
                contentPadding = PaddingValues(
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp
                )
            ) {
                item(contentType = "title") {
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = DetailHeaderHeight).padding(horizontal = 68.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            style = PixelTheme.typography.heading,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { heading() }
                        )
                    }
                }
                content()
            }
            PixelLiquidGlassCircleButton(
                onClick = onDismiss,
                size = 48.dp,
                customBackdropLayer = layer,
                customBackdropRootOrigin = origin,
                pixelSizePxOverride = pixelSizePx,
                tintAmountOverride = tintAmount,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 12.dp)
                    .semantics { contentDescription = closeCd }
            ) {
                PixelTinyIcon(type = "close", modifier = Modifier.align(Alignment.Center).size(20.dp))
            }
        }
    }
}

/** The page itself: the people first, then the data, the fonts, the libraries and the licenses. */
private fun LazyListScope.credits(onLicense: (License) -> Unit) {
    item(contentType = "section") {
        Section(stringResource(R.string.licenses_people)) {
            WebRow(
                title = AUTHOR,
                url = AUTHOR_URL,
                captions = listOf(stringResource(R.string.licenses_author_note))
            )
            RowRule()
            WebRow(
                title = stringResource(R.string.licenses_landmarks, LANDMARKS_DESIGNER),
                url = LANDMARKS_DESIGNER_URL,
                captions = listOf(stringResource(R.string.licenses_waves_note))
            )
        }
    }
    item(contentType = "section") {
        Section(stringResource(R.string.licenses_section_data)) {
            DataSources.forEachIndexed { index, source ->
                if (index > 0) RowRule()
                WebRow(source.name, source.url, listOf(stringResource(source.note)))
            }
        }
    }
    item(contentType = "section") {
        Section(stringResource(R.string.licenses_section_fonts)) {
            BundledFonts.forEachIndexed { index, font ->
                if (index > 0) RowRule()
                TextRow(
                    title = font.name,
                    captions = listOfNotNull(font.note?.let { stringResource(it) }, font.copyright, License.OFL.title),
                    onClick = { onLicense(License.OFL) }
                )
            }
        }
    }
    item(contentType = "section") {
        Section(stringResource(R.string.licenses_section_libraries)) {
            Libraries.forEachIndexed { index, library ->
                if (index > 0) RowRule()
                TextRow(
                    title = library.name,
                    captions = listOf(library.by, library.license.title),
                    onClick = { onLicense(library.license) }
                )
                if (library.source != null) {
                    WebRow(stringResource(R.string.licenses_source), library.source, listOf(library.source))
                }
            }
        }
    }
    item(contentType = "section") {
        Section(stringResource(R.string.licenses_section_texts)) {
            License.entries.forEachIndexed { index, license ->
                if (index > 0) RowRule()
                val url = license.url
                if (url == null) {
                    TextRow(license.title, emptyList()) { onLicense(license) }
                } else {
                    WebRow(license.title, url, emptyList())
                }
            }
        }
    }
    item(contentType = "note") { Footnote(stringResource(R.string.licenses_forecast_note)) }
}

@Composable
private fun Section(title: String, rows: @Composable () -> Unit) {
    Box(Modifier.semantics(mergeDescendants = true) { heading() }) { SectionTitle(title) }
    DetailCard(padding = 0.dp, margin = 12.dp) { rows() }
}

/** A row that leads to a page on the web. */
@Composable
private fun WebRow(title: String, url: String, captions: List<String>) {
    val context = LocalContext.current
    LinkRow(
        title = title,
        captions = captions,
        action = stringResource(R.string.licenses_open_link),
        onClick = { context.openLink(Uri.parse(url)) }
    ) {
        PixelTinyIcon(type = "open_out", tint = DetailColors.Muted, modifier = Modifier.size(15.dp))
    }
}

/** A row that opens a license's text in the app. */
@Composable
private fun TextRow(title: String, captions: List<String>, onClick: () -> Unit) =
    LinkRow(title, captions, action = stringResource(R.string.licenses_read), onClick = onClick) { Chevron() }

/** The chevron on its side, pointing at what comes next. */
@Composable
internal fun Chevron() =
    PixelTinyIcon(type = "chevron_down", tint = DetailColors.Muted, modifier = Modifier.size(12.dp).graphicsLayer { rotationZ = -90f })

/** A name, grey lines about it and an [icon] that says where a tap leads. */
@Composable
private fun LinkRow(title: String, captions: List<String>, action: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClickLabel = action,
                onClick = onClick
            )
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = SheetText.row)
            captions.forEach { Text(text = it, style = SheetText.note) }
        }
        Spacer(Modifier.width(12.dp))
        icon()
    }
}
