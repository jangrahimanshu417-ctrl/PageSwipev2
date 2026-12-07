package com.pageswipe.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

/**
 * v2.9.1: the app-wide Coil ImageLoader. Every AsyncImage and `context.imageLoader` call uses this
 * one loader, so book covers share a 20% memory cache and a 250 MB disk cache that ignores the
 * servers' short cache headers (a cover image never changes for the same URL).
 */
class PageSwipeApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        CoverMemory.loadInBackground(this)
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("cover_cache"))
                    .maxSizeBytes(250L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(250)
            .allowRgb565(true)
            .build()
}
