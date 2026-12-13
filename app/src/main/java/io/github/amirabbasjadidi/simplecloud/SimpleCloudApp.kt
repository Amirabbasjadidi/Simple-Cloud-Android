package io.github.amirabbasjadidi.simplecloud

import android.app.Application
import android.content.Context
import android.content.res.Resources
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import io.github.amirabbasjadidi.simplecloud.auth.Account
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class SimpleCloudApp : Application(), SingletonImageLoader.Factory {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppSettings.wrap(base))

    /** The language or theme chosen since start (see AppSettings.appResources). */
    override fun getResources(): Resources = AppSettings.appResources ?: super.getResources()

    override fun onCreate() {
        super.onCreate()
        Account.load(this)
        io.github.amirabbasjadidi.simplecloud.update.Updater.load(this)
    }

    /**
     * Coil (thumbnails, pictures): at most 3 downloads at a time so the server isn't asked for many video
     * frames at once, and 30 s to answer, since a `missing` video thumbnail is made on that request.
     * Only tiles on screen load; Coil's disk cache keeps what loaded.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = {
                OkHttpClient.Builder()
                    .dispatcher(Dispatcher().apply { maxRequestsPerHost = 3 })
                    .readTimeout(30, TimeUnit.SECONDS)
                    .build()
            }))
        }
        .build()
}
