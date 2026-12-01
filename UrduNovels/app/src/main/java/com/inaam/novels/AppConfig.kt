package com.inaam.novels

/**
 * Sab se zaroori settings ek jagah. Ad unit IDs aur catalog URL
 * app/build.gradle.kts ke upar wale hisse me hain.
 */
object AppConfig {
    /** Kitab parhte hue har itne waqt baad ad aye (20 minute). */
    const val READING_AD_INTERVAL_MS = 20 * 60 * 1000L

    /** Ad dikhane se pehle chhota countdown (seconds) taake reader achanak click na kare. */
    const val AD_COUNTDOWN_SECONDS = 3

    /** Book kholte waqt ad load hone ka zyada se zyada intezar. Is ke baad book bina ad ke khul jati hai. */
    const val OPEN_AD_MAX_WAIT_MS = 3500L

    /** Do ads ke darmiyan kam se kam waqfa, taake foran dobara ad na aye. */
    const val MIN_GAP_BETWEEN_ADS_MS = 20_000L

    /** Reader me screenshot / screen recording band (books ki hifazat). */
    const val BLOCK_SCREENSHOTS = true

    /** Books phone ki private cache me rakhi jati hain taake dobara foran khulen. */
    const val MAX_CACHE_BYTES = 500L * 1024 * 1024

    const val CATALOG_URL: String = BuildConfig.CATALOG_URL

    // Admin panel in files ko GitHub repo me likhta hai.
    const val GITHUB_OWNER: String = BuildConfig.GITHUB_OWNER
    const val GITHUB_REPO: String = BuildConfig.GITHUB_REPO
    const val GITHUB_BRANCH: String = BuildConfig.GITHUB_BRANCH
    const val CATALOG_DIR = "catalog"

    /** GitHub API se ek file zyada se zyada itni bari upload ho sakti hai. */
    const val MAX_UPLOAD_BYTES = 95L * 1024 * 1024

    /** App ke naam par itni baar tap karne se admin panel khulta hai. */
    const val ADMIN_TAPS = 5
}
