package ru.mesh.expressive.data.local

import android.content.SharedPreferences

/** Keeps the session usable for this process when secure storage cannot be opened. */
internal class VolatileSessionPreferences : SharedPreferences {
    private val values = mutableMapOf<String, Any>()
    private fun read(key: String): Any? = synchronized(values) { values[key] }

    override fun getAll(): Map<String, *> = synchronized(values) { values.toMap() }
    override fun contains(key: String) = read(key) != null
    override fun getString(key: String, defValue: String?) = read(key) as? String ?: defValue
    override fun getInt(key: String, defValue: Int) = read(key) as? Int ?: defValue
    override fun getLong(key: String, defValue: Long) = read(key) as? Long ?: defValue
    override fun getFloat(key: String, defValue: Float) = read(key) as? Float ?: defValue
    override fun getBoolean(key: String, defValue: Boolean) = read(key) as? Boolean ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
        (read(key) as? Set<String>)?.toMutableSet() ?: defValues

    // SessionManager neither registers preference listeners nor exposes this object.
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        private var clearAll = false
        private fun put(key: String, value: Any?) = apply { pending[key] = value }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, values: MutableSet<String>?) = put(key, values?.toSet())
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun remove(key: String) = put(key, null)
        override fun clear() = apply { clearAll = true }
        override fun apply() { commit() }
        override fun commit(): Boolean = synchronized(values) {
            if (clearAll) values.clear()
            pending.forEach { (key, value) ->
                if (value == null) values.remove(key) else values[key] = value
            }
            pending.clear()
            clearAll = false
            true
        }
    }
}
