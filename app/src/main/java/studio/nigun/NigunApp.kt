package studio.nigun

import android.app.Application

class NigunApp : Application() {
    override fun onCreate() {
        super.onCreate()
        studio.nigun.ui.theme.Fonts.install()
    }
}

