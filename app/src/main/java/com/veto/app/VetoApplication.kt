package com.veto.app

import android.app.Application
import com.veto.app.data.VetoRepository

class VetoApplication : Application() {
    private var _repository: VetoRepository? = null
    val repository: VetoRepository
        get() {
            if (_repository == null) {
                _repository = VetoRepository(this)
            }
            return _repository!!
        }

    override fun onCreate() {
        super.onCreate()
        // Initialize repository
        repository
    }
}