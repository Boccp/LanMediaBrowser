package com.lanmediabrowser

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.lanmediabrowser.ui.AppScreen
import com.lanmediabrowser.ui.MainViewModel
import com.lanmediabrowser.ui.screens.BrowserScreen
import com.lanmediabrowser.ui.screens.HomePathsScreen
import com.lanmediabrowser.ui.screens.ImageViewerScreen
import com.lanmediabrowser.ui.screens.VideoPlayerScreen
import com.lanmediabrowser.ui.theme.LanMediaTheme

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onResume() {
        super.onResume()
        vm.onAppResumed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        setContent {
            LanMediaTheme {
                val screen by vm.screen.collectAsState()

                BackHandler(enabled = screen !is AppScreen.Home) {
                    vm.navigateBack()
                }

                when (val target = screen) {
                    AppScreen.Home -> HomePathsScreen(vm = vm)
                    is AppScreen.Browser -> BrowserScreen(
                        currentPath = target.path,
                        vm = vm
                    )
                    is AppScreen.VideoPlayer -> VideoPlayerScreen(
                        playlist = target.playlist,
                        initialIndex = target.initialIndex,
                        folderPath = target.folderPath,
                        vm = vm
                    )
                    is AppScreen.ImageViewer -> ImageViewerScreen(
                        images = target.images,
                        initialIndex = target.initialIndex,
                        folderPath = target.folderPath,
                        vm = vm
                    )
                }
            }
        }
    }
}
