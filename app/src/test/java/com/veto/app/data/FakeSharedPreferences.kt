package com.veto.app.data

import android.content.SharedPreferences

/**
 * Implementação em memória de SharedPreferences para testes JVM — sem
 * Robolectric/emulador, determinística e rápida. Reproduz as semânticas que
 * o VetoRepository depende: commit() síncrono e listener disparado na hora
 * (inclusive com key == null no clear(), como faz o Android real).
 */
class FakeSharedPreferences : SharedPreferences {

    private val map = HashMap<String, Any?>()
    private val listeners = mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    private val lock = Any()

    /** Simula falha de disco: commit() devolve false e nada é gravado. */
    var failCommits = false

    private inner class FakeEditor : SharedPreferences.Editor {
        private val staged = HashMap<String, Any?>()
        private var clearPending = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor = apply {
            checkOpen()
            staged[key] = value
        }

        override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply {
            checkOpen()
            staged[key] = values
        }

        override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply {
            checkOpen()
            staged[key] = value
        }

        override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply {
            checkOpen()
            staged[key] = value
        }

        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply {
            checkOpen()
            staged[key] = value
        }

        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply {
            checkOpen()
            staged[key] = value
        }

        override fun remove(key: String): SharedPreferences.Editor = apply {
            checkOpen()
            staged[key] = REMOVED
        }

        override fun clear(): SharedPreferences.Editor = apply {
            checkOpen()
            clearPending = true
        }

        override fun commit(): Boolean {
            if (failCommits) return false
            synchronized(lock) {
                if (clearPending) {
                    map.clear()
                    clearPending = false
                    // Semântica do Android: clear() notifica com key == null
                    notifyListeners(null)
                }
                for ((key, value) in staged) {
                    if (value === REMOVED) map.remove(key) else map[key] = value
                    notifyListeners(key)
                }
                staged.clear()
            }
            return true
        }

        override fun apply() {
            commit()
        }

        private fun checkOpen() {
            if (!isOpen) throw IllegalStateException("Editor already committed")
        }

        var isOpen = true
    }

    private object REMOVED

    override fun getAll(): MutableMap<String, *> = synchronized(lock) { map.toMutableMap() }

    override fun getString(key: String, defValue: String?): String? =
        synchronized(lock) { (map[key] as? String) ?: defValue }

    override fun getStringSet(key: String, defValue: MutableSet<String>?): MutableSet<String>? =
        synchronized(lock) { (map[key] as? MutableSet<String>) ?: defValue }

    override fun getInt(key: String, defValue: Int): Int =
        synchronized(lock) { (map[key] as? Int) ?: defValue }

    override fun getLong(key: String, defValue: Long): Long =
        synchronized(lock) { (map[key] as? Long) ?: defValue }

    override fun getFloat(key: String, defValue: Float): Float =
        synchronized(lock) { (map[key] as? Float) ?: defValue }

    override fun getBoolean(key: String, defValue: Boolean): Boolean =
        synchronized(lock) { (map[key] as? Boolean) ?: defValue }

    override fun contains(key: String): Boolean = synchronized(lock) { map.containsKey(key) }

    override fun edit(): SharedPreferences.Editor = FakeEditor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        synchronized(lock) { listeners.add(listener) }
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        synchronized(lock) { listeners.remove(listener) }
    }

    private fun notifyListeners(key: String?) {
        for (listener in listeners.toList()) {
            listener.onSharedPreferenceChanged(this, key)
        }
    }
}
