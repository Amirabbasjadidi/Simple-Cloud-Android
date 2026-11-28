package io.github.amirabbasjadidi.simplecloud

import android.app.Application
import android.content.Context

class SimpleCloudApp : Application() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.wrap(base))
}
