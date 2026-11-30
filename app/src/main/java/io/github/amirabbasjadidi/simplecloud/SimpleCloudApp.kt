package io.github.amirabbasjadidi.simplecloud

import android.app.Application
import android.content.Context
import android.content.res.Resources
import io.github.amirabbasjadidi.simplecloud.auth.Account

class SimpleCloudApp : Application() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppSettings.wrap(base))

    /** The language or theme chosen since start (see AppSettings.appResources). */
    override fun getResources(): Resources = AppSettings.appResources ?: super.getResources()

    override fun onCreate() {
        super.onCreate()
        Account.load(this)
        io.github.amirabbasjadidi.simplecloud.update.Updater.load(this)
    }
}
