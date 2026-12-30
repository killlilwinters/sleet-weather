package com.sleetweather.app.widget

import android.content.Context

/** Whether "My Location" is shown outside the app, and so should follow the phone in the background. */
internal class MyLocationOutside(val isAnywhere: Boolean, val isInWallpaperOnly: Boolean) {
    companion object {
        fun of(context: Context): MyLocationOutside {
            val store = WidgetStore(context)
            val isOnWidget = store.hasMyLocationWidget(Widgets.placedIds(context))
            val isAnywhere = isOnWidget || store.hasMyLocationWidget(Widgets.cityIds(context))
            return MyLocationOutside(isAnywhere, isInWallpaperOnly = isAnywhere && !isOnWidget)
        }
    }
}
