package com.sparkweather.app.widget

import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.util.SizeF
import android.util.TypedValue
import android.widget.RemoteViews
import com.sparkweather.app.R

internal fun SizeF.dp() = WidgetDp(width, height)

internal fun WidgetDp.size() = SizeF(width, height)

internal fun ByteArray.icon(): Icon = Icon.createWithData(this, 0, size)

/** What the launcher gets for a widget that moves, in all its sizes. */
internal fun FilmRoll.views(context: Context, click: PendingIntent?): RemoteViews {
    // All films go there in the same message
    val sentBytes = reels.sumOf { it.bytes }
    val moving = reels.flatMap { reel -> reel.edges.map { it.size.size() to reel.views(context, it, isTinted, description, click, sentBytes) } }
    val still = stills.map { it.size.size() to it.views(context, isTinted, description, click) }
    val all = (moving + still).toMap()
    return all.values.singleOrNull() ?: RemoteViews(all)
}

private fun StillSize.views(context: Context, isTinted: Boolean, description: String, click: PendingIntent?) =
    RemoteViews(context.packageName, if (isTinted) R.layout.widget_tinted else R.layout.widget_frame).apply {
        setImageViewIcon(R.id.widget_image, (content ?: ground).icon())
        if (content != null) setImageViewIcon(R.id.widget_ground, ground.icon())
        setContentDescription(R.id.widget_image, description)
        if (click != null) setOnClickPendingIntent(R.id.widget_root, click)
    }

/** @param sentBytes how much film goes to the launcher in the same message. */
internal fun FilmReel.views(context: Context, edge: FilmEdge, isTinted: Boolean, description: String, click: PendingIntent?, sentBytes: Int = bytes): RemoteViews {
    // See PalettePng.padded: a few small pictures may go as they are
    val least = if (sentBytes > MOST_INLINE_BYTES) SHARED_FROM_BYTES else 0
    val all = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
    frames.forEachIndexed { i, frame ->
        all.addItem(i.toLong(), RemoteViews(context.packageName, if (isTinted) R.layout.widget_film_frame_tinted else R.layout.widget_film_frame).apply {
            setImageViewIcon(R.id.widget_image, PalettePng.padded(frame[edge.film], least).icon())
        })
    }
    return RemoteViews(context.packageName, if (isTinted) R.layout.widget_film_tinted else R.layout.widget_film).apply {
        setImageViewIcon(R.id.widget_ground, edge.ground.icon())
        setImageViewIcon(R.id.widget_image, edge.content.icon())
        setRemoteAdapter(R.id.widget_film, all.build())
        listOf(
            RemoteViews.MARGIN_LEFT to edge.left,
            RemoteViews.MARGIN_TOP to edge.top,
            RemoteViews.MARGIN_RIGHT to edge.right,
            RemoteViews.MARGIN_BOTTOM to edge.bottom
        ).forEach { (side, px) -> setViewLayoutMargin(R.id.widget_film, side, px.toFloat(), TypedValue.COMPLEX_UNIT_PX) }
        setContentDescription(R.id.widget_image, description)
        if (click != null) setOnClickPendingIntent(R.id.widget_root, click)
    }
}

/** A message between apps holds a megabyte for all that is under way, and only half of one to a launcher. */
private const val MOST_INLINE_BYTES = 150 * 1024

/** Android shares the memory of anything larger than 16 KB instead. */
private const val SHARED_FROM_BYTES = 16 * 1024 + 64
