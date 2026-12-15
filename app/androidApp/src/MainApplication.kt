package incident.android

import android.app.Application
import incident.client.di.initKoin
import org.koin.android.ext.koin.androidContext

class MainApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        // the backend address is configured in res/values/config.xml
        initKoin(serverUrl = getString(R.string.server_url)) {
            androidContext(this@MainApplication)
        }
    }
}
