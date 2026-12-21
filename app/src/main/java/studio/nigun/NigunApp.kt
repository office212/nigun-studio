package studio.nigun

import android.app.Application

open class NigunApp : Application() {
    override fun onCreate() {
        super.onCreate()
        StartupTrace.section("app.fonts") { studio.nigun.ui.theme.Fonts.install() }
    }
}

