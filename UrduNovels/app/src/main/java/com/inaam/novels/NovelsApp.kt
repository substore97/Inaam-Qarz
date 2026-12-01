package com.inaam.novels

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.inaam.novels.ads.AdManager
import com.inaam.novels.data.CatalogRepository
import com.inaam.novels.data.PdfCache
import com.inaam.novels.data.ProgressStore
import com.inaam.novels.data.Settings
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class NovelsApp : Application(), ImageLoaderFactory {

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val settings by lazy { Settings(this) }
    val catalog by lazy { CatalogRepository(this, httpClient) }
    val progress by lazy { ProgressStore(this) }
    val pdfCache by lazy { PdfCache(this, httpClient) }
    val ads by lazy { AdManager(this) }

    override fun onCreate() {
        super.onCreate()
        applySavedLanguage()
    }

    /** English is the default; the user can switch to Urdu from the top bar. */
    private fun applySavedLanguage() {
        val current = AppCompatDelegate.getApplicationLocales()
        if (Build.VERSION.SDK_INT >= 33 && !current.isEmpty) {
            // User may have changed it from Android settings → respect that.
            current[0]?.language?.let { if (it == "en" || it == "ur") settings.language = it }
            return
        }
        val wanted = settings.language
        if (current.toLanguageTags() != wanted) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(wanted))
        }
    }

    fun setLanguage(lang: String) {
        settings.language = lang
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang))
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(httpClient)
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.15).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("covers"))
                    .maxSizeBytes(60L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .respectCacheHeaders(false)
            .build()
}

val Context.app: NovelsApp get() = applicationContext as NovelsApp
