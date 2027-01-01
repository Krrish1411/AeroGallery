package io.github.krrish1411.aerogallery

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.video.VideoFrameDecoder
import io.github.krrish1411.aerogallery.bridge.JxlCoilDecoder
import io.github.krrish1411.aerogallery.bridge.LocalThumbFetcher
import io.github.krrish1411.aerogallery.bridge.LocalThumbKeyer
import io.github.krrish1411.aerogallery.data.AeroDatabase
import io.github.krrish1411.aerogallery.data.AeroPreferences
import io.github.krrish1411.aerogallery.data.BackgroundThumbPrewarmer
import io.github.krrish1411.aerogallery.data.HardCacheManager
import io.github.krrish1411.aerogallery.data.MediaRepository
import io.github.krrish1411.aerogallery.data.VaultBackupManager
import io.github.krrish1411.aerogallery.data.VaultRepository
import io.github.krrish1411.aerogallery.data.people.PeopleAddonManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okio.Path.Companion.toOkioPath
import java.io.File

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
    val thumbPrewarmer: BackgroundThumbPrewarmer by lazy { BackgroundThumbPrewarmer(this, cacheManager) }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        VaultBackupManager.recoverInterruptedRestore(this)
        preferences = AeroPreferences(this)
        database = AeroDatabase.getInstance(this)
        cacheManager = HardCacheManager(this, preferences)
        mediaRepository = MediaRepository(this, database, cacheManager)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val capMb = cacheManager.getFastCacheCapMb()
        return ImageLoader.Builder(context)
            .components {
                add(LocalThumbKeyer())
                add(LocalThumbFetcher.Factory(this@AeroGalleryApp, cacheManager))
                add(VideoFrameDecoder.Factory())
                add(JxlCoilDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.22)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_disk").apply { mkdirs() }.toOkioPath())
                    .maxSizeBytes((capMb.toLong() * 1024L * 1024L) / 4L)
                    .build()
            }
            .build()
    }
}
