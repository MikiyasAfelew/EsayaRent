package com.renteasy.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.renteasy.app.data.FavoritesManager
import dagger.hilt.android.HiltAndroidApp
import org.osmdroid.config.Configuration
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class RentEasyApp : Application(), ImageLoaderFactory {

    /**
     * Eagerly created so the session observer is active even if the user never opens a screen
     * that injects it. This guarantees favourites are cleared immediately on logout.
     */
    @Suppress("unused")
    @Inject
    lateinit var favoritesManager: FavoritesManager

    override fun onCreate() {
        super.onCreate()
        configureOsmDroid()
    }

    /**
     * OSMDroid needs a meaningful tile-cache location and user agent before the first map is
     * created. Keep the cache in app storage so no legacy storage permission is required.
     */
    private fun configureOsmDroid() {
        @Suppress("DEPRECATION")
        val preferences = android.preference.PreferenceManager.getDefaultSharedPreferences(this)
        Configuration.getInstance().apply {
            load(this@RentEasyApp, preferences)
            userAgentValue = packageName
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(osmdroidBasePath, "tiles")
        }
    }

    /**
     * Global Coil ImageLoader used by every AsyncImage in the app.
     *
     * Key settings:
     *  - respectCacheHeaders(false): Firebase Storage and some CDNs send "Cache-Control: no-cache"
     *    which would force Coil to re-download the image on every composition. We override this so
     *    images are cached locally regardless of server headers.
     *  - 50 MB disk cache: property listing photos load instantly on re-visit.
     *  - 25% memory cache: avoids grey flicker while scrolling the Discovery Feed.
     *  - crossfade(400ms): smooth fade-in instead of a jarring snap.
     */
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .crossfade(true)
            .crossfade(400)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25) // 25% of available app memory
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(50L * 1024 * 1024) // 50 MB on-device cache
                    .build()
            }
            .components {
                add(com.renteasy.app.data.image.Base64Fetcher.UriFactory())
                add(com.renteasy.app.data.image.Base64Fetcher.Factory())
            }
            .respectCacheHeaders(false) // ignore server no-cache headers
            .build()
    }
}
