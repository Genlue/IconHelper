package com.iconhelper.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.iconhelper.app.data.IconRepository
import com.iconhelper.app.data.ItunesIconClient

class IconHelperApp : Application(), ImageLoaderFactory {
    lateinit var repository: IconRepository
        private set

    @Volatile
    var bypassProxyForSearch: Boolean = true

    override fun onCreate() {
        super.onCreate()
        repository = IconRepository(this)
    }

    override fun newImageLoader(): ImageLoader {
        // Ensure Coil thumbnail requests for Apple mzstatic icons also bypass the system proxy!
        val httpClient = ItunesIconClient.createCoilClient { bypassProxyForSearch }
        return ImageLoader.Builder(this)
            .okHttpClient(httpClient)
            .crossfade(true)
            .build()
    }
}
