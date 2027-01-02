package com.sleetweather.core.shaders

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle

/** Holds what the GPU paints against what Kotlin paints, on a real phone: [TreeOnGpuCheck] and [ClothesOnGpuCheck], or with `-e what tree` one of them. */
class OnGpuCheck : Instrumentation() {
    private lateinit var arguments: Bundle

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        this.arguments = arguments ?: Bundle()
        start()
    }

    override fun onStart() {
        super.onStart()
        val what = arguments.getString("what")
        var isGood = true
        if (what == null || what == "tree") isGood = TreeOnGpuCheck(context, arguments, ::say).run()
        if (what == null || what == "clothes") isGood = ClothesOnGpuCheck(context, arguments, ::say).run() && isGood
        finish(if (isGood) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle())
    }

    private fun say(line: String) = sendStatus(0, Bundle().apply { putString(REPORT_KEY_STREAMRESULT, line + "\n") })
}
