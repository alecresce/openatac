package it.atacmerda.app

import android.app.Application
import org.maplibre.android.MapLibre

class AtacMerdaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
    }
}
