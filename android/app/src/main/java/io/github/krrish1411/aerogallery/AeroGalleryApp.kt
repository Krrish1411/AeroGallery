package io.github.krrish1411.aerogallery

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import coil3.video.VideoFrameDecoder
import io.github.krrish1411.aerogallery.bridge.JxlCoilDecoder
import io.github.krrish1411.aerogallery.data.AeroDatabase
import io.github.krrish1411.aerogallery.data.AeroPreferences
import io.github.krrish1411.aerogallery.data.HardCacheManager
import io.github.krrish1411.aerogallery.data.MediaRepository
import io.github.krrish1411.aerogallery.data.VaultRepository
import io.github.krrish1411.aerogallery.data.people.PeopleAddonManager
import okio.Path.Companion.toOkioPath

class AeroGalleryApp : Application(), SingletonImageLoader.Factory {

    lateinit var preferences: AeroPreferences
        private set
    lateinit var database: AeroDatabase
        private set
    lateinit var cacheManager: HardCacheManager
        private set
    lateinit var mediaRepository: MediaRepository
        private set
    val vaultRepository: VaultRepository by lazy { VaultRepository(this) }
    val peopleAddonManager: PeopleAddonManager by lazy { PeopleAddonManager(this) }

    override fun onCreate() {
        super.onCreate()
        preferences = AeroPreferences(this)
        database = AeroDatabase.getInstance(this)
        cacheManager = HardCacheManager(this, preferences)
        mediaRepository = MediaRepository(this, database, cacheManager)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(VideoFrameDecoder.Factory())
                add(JxlCoilDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.08)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheManager.getThumbCacheDir().toOkioPath())
                    .maxSizeBytes(100L * 1024L * 1024L)
                    .build()
            }
            .crossfade(120)
            .build()
    }
}
