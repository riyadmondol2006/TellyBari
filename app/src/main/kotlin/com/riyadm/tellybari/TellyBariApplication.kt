package com.riyadm.tellybari

import android.app.Application
import android.app.UiModeManager
import android.content.res.Configuration
import androidx.work.Configuration as WorkConfiguration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.riyadm.tellybari.core.ui.AppGraph
import com.riyadm.tellybari.core.ui.AppGraphOwner
import okhttp3.Dispatcher
import java.util.concurrent.TimeUnit

class TellyBariApplication : Application(), AppGraphOwner, WorkConfiguration.Provider, SingletonImageLoader.Factory {

    private val container: AppContainer by lazy { AppContainer(this) }

    override val graph: AppGraph get() = container

    override val workManagerConfiguration: WorkConfiguration
        get() = WorkConfiguration.Builder()
            .setWorkerFactory(container.data.workerFactory)
            .setMinimumLoggingLevel(android.util.Log.WARN)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Schedules periodic refresh work and refreshes stale data in the background. Never blocks start-up.
        container.data.onAppStart()
    }

    /**
     * Logos get short timeouts (the shared client's are sized for multi-megabyte playlists): a slow logo host must
     * fall back to the monogram within seconds, not hold a connection slot for 30 s.
     */
    private val logoClient by lazy {
        container.data.okHttpClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .followSslRedirects(true)
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = 8 })
            .build()
    }

    /** Channel logos: shared OkHttp connection pool, bounded caches, no crossfade on TV (cheap boxes, instant focus). */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val isTv = (getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION)
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { logoClient })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, if (isTv) 0.12 else 0.18).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("logos")).maxSizeBytes(64L * 1024 * 1024).build() }
            .crossfade(!isTv)
            .build()
    }
}
