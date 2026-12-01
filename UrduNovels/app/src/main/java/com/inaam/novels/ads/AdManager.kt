package com.inaam.novels.ads

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.inaam.novels.AppConfig
import com.inaam.novels.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Handles Google consent (GDPR) + interstitial ads.
 * Ads NEVER block the app: if an ad isn't ready in time, the book simply opens.
 */
class AdManager(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sdkStarted = AtomicBoolean(false)
    private val _sdkReady = MutableStateFlow(false)
    val sdkReady: StateFlow<Boolean> = _sdkReady.asStateFlow()

    private var interstitial: InterstitialAd? = null
    private var isLoading = false
    private var retryAttempt = 0
    private var lastAdShownAt = 0L
    private val _adReady = MutableStateFlow(false)

    var isShowing = false
        private set

    /** Call from the Activity once. Shows the consent form only where required by law. */
    fun gatherConsentAndInit(activity: Activity) {
        val consent: ConsentInformation = UserMessagingPlatform.getConsentInformation(activity)
        val params = ConsentRequestParameters.Builder().build()
        consent.requestConsentInfoUpdate(
            activity, params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    if (error != null) Log.w(TAG, "Consent form: ${error.message}")
                    if (consent.canRequestAds()) startSdk()
                }
            },
            { error ->
                Log.w(TAG, "Consent update failed: ${error.message}")
                startSdk()
            },
        )
        // Previous session's consent is enough to start right away.
        if (consent.canRequestAds()) startSdk()
    }

    private fun startSdk() {
        if (!sdkStarted.compareAndSet(false, true)) return
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { MobileAds.initialize(appContext) {} }
            }
            _sdkReady.value = true
            preload()
        }
    }

    fun preload() {
        if (!_sdkReady.value || interstitial != null || isLoading) return
        isLoading = true
        InterstitialAd.load(
            appContext, BuildConfig.INTERSTITIAL_ID, AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitial = ad
                    isLoading = false
                    retryAttempt = 0
                    _adReady.value = true
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    Log.w(TAG, "Interstitial failed: ${error.message}")
                    interstitial = null
                    isLoading = false
                    _adReady.value = false
                    // Retry with back-off: 5s, 10s, 20s ... max 2 min.
                    val wait = (5_000L shl retryAttempt.coerceAtMost(5)).coerceAtMost(120_000L)
                    retryAttempt++
                    scope.launch { delay(wait); preload() }
                }
            },
        )
    }

    fun isReady(): Boolean = interstitial != null

    private fun gapOk() = SystemClock.elapsedRealtime() - lastAdShownAt >= AppConfig.MIN_GAP_BETWEEN_ADS_MS

    /**
     * Shows an interstitial if possible. Waits at most [maxWaitMs] for one to load.
     * Always returns (never hangs) – true if an ad was shown and closed.
     */
    suspend fun showAd(activity: Activity, maxWaitMs: Long = 0L): Boolean {
        if (isShowing || !gapOk()) return false
        if (interstitial == null) {
            preload()
            if (maxWaitMs <= 0) return false
            withTimeoutOrNull(maxWaitMs) { _adReady.first { it } } ?: return false
        }
        val ad = interstitial ?: return false
        if (activity.isFinishing || activity.isDestroyed) return false
        interstitial = null
        _adReady.value = false
        isShowing = true
        return suspendCancellableCoroutine { cont ->
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    lastAdShownAt = SystemClock.elapsedRealtime()
                }

                override fun onAdDismissedFullScreenContent() {
                    finish(true)
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    finish(false)
                }

                private fun finish(shown: Boolean) {
                    isShowing = false
                    lastAdShownAt = SystemClock.elapsedRealtime()
                    preload()
                    if (cont.isActive) cont.resume(shown)
                }
            }
            ad.show(activity)
        }
    }

    companion object {
        private const val TAG = "AdManager"
    }
}
