package com.inaam.novels

import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.inaam.novels.ui.admin.AdminScreen
import com.inaam.novels.ui.home.HomeScreen
import com.inaam.novels.ui.reader.ReaderScreen
import com.inaam.novels.ui.theme.NovelsTheme

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        app.ads.gatherConsentAndInit(this)

        setContent {
            NovelsTheme {
                val nav = rememberNavController()
                NavHost(
                    navController = nav,
                    startDestination = "home",
                    enterTransition = { slideInHorizontally { it / 4 } + fadeIn() },
                    exitTransition = { fadeOut() },
                    popEnterTransition = { fadeIn() },
                    popExitTransition = { slideOutHorizontally { it / 4 } + fadeOut() },
                ) {
                    composable("home") {
                        HomeScreen(
                            onOpenBook = { book ->
                                nav.navigate("reader/${Uri.encode(book.id)}") { launchSingleTop = true }
                            },
                            onOpenAdmin = { nav.navigate("admin") { launchSingleTop = true } },
                        )
                    }
                    composable("admin") {
                        AdminScreen(onBack = { nav.popBackStack() })
                    }
                    composable(
                        "reader/{bookId}",
                        arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
                    ) { entry ->
                        val id = entry.arguments?.getString("bookId").orEmpty()
                        ReaderScreen(bookId = id, onBack = { nav.popBackStack() })
                    }
                }
            }
        }
    }
}
