package `in`.loopax.ramiz.eventflow

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import `in`.loopax.ramiz.eventflow.core.security.AppLock
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

class EventFlowApp : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        VenueTheme.init(container.prefs)
        AppLock.install()
    }

    override fun newImageLoader(): ImageLoader = container.images
}
