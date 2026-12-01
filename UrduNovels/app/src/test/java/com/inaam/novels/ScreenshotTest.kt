package com.inaam.novels

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.inaam.novels.ui.home.HomeScreen
import com.inaam.novels.ui.theme.NovelsTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders screens to PNG files (build/screenshots) so the UI can be reviewed without a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun save(name: String) {
        rule.mainClock.advanceTimeBy(2000)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun homeEnglish() {
        rule.setContent { NovelsTheme { HomeScreen(onOpenBook = {}) } }
        save("home_en")
        rule.onNodeWithText("Recent").performClick()
        rule.mainClock.advanceTimeBy(1000)
        save("recent_en")
    }

    @Config(qualifiers = "ur-w393dp-h851dp-xxhdpi")
    @Test fun homeUrdu() {
        rule.setContent { NovelsTheme { HomeScreen(onOpenBook = {}) } }
        save("home_ur")
    }

    @Config(qualifiers = "w393dp-h851dp-night-xxhdpi")
    @Test fun homeDark() {
        rule.setContent { NovelsTheme { HomeScreen(onOpenBook = {}) } }
        save("home_dark")
    }
}
