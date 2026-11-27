package com.glowlinks.garden.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.glowlinks.garden.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
