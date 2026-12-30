package com.sleetweather.app.widget

import android.content.SharedPreferences

internal class MemoryPreferences(stored: Map<String, Any>) : SharedPreferences {
    private val values = HashMap(stored)
    override fun getAll(): Map<String, *> = values
    override fun getString(key: String, default: String?): String? = values[key] as String? ?: default
    override fun getInt(key: String, default: Int): Int = values[key] as Int? ?: default
    override fun contains(key: String) = key in values
    override fun getStringSet(key: String, default: Set<String>?) = throw UnsupportedOperationException()
    override fun getLong(key: String, default: Long) = throw UnsupportedOperationException()
    override fun getFloat(key: String, default: Float) = throw UnsupportedOperationException()
    override fun getBoolean(key: String, default: Boolean): Boolean = values[key] as Boolean? ?: default
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    override fun edit() = object : SharedPreferences.Editor {
        // As on Android: what is removed goes first, whatever the order of the calls
        private val removed = HashSet<String>()
        private val put = HashMap<String, Any>()

        private fun set(key: String, value: Any?) = apply {
            if (value == null) remove(key) else {
                removed -= key
                put[key] = value
            }
        }

        override fun putString(key: String, value: String?) = set(key, value)
        override fun putInt(key: String, value: Int) = set(key, value)
        override fun putStringSet(key: String, value: Set<String>?) = set(key, value)
        override fun putLong(key: String, value: Long) = set(key, value)
        override fun putFloat(key: String, value: Float) = set(key, value)
        override fun putBoolean(key: String, value: Boolean) = set(key, value)
        override fun clear() = apply { removed += values.keys }

        override fun remove(key: String) = apply {
            put -= key
            removed += key
        }

        override fun commit(): Boolean {
            values -= removed
            values += put
            return true
        }

        override fun apply() {
            commit()
        }
    }
}
