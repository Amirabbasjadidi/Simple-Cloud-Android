package io.github.amirabbasjadidi.simplecloud

import android.app.Application
import android.content.Context
import io.github.amirabbasjadidi.simplecloud.auth.Account

class SimpleCloudApp : Application() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.wrap(base))

    override fun onCreate() {
        super.onCreate()
        Account.load(this)
    }
}
