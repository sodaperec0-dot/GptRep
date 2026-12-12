package ru.mesh.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.ComposeUIViewController
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import platform.UIKit.UIViewController

interface ReMeshNavigationObserver {
    fun changed(connected: Boolean, selection: Int, busy: Boolean, glass: Boolean, dark: Boolean)
}

class ReMeshNavigation(private val observer: ReMeshNavigationObserver) {
    internal var selection by mutableIntStateOf(0)
        private set

    fun select(index: Int) {
        if (index in 0..4) selection = index
    }

    internal fun report(connected: Boolean, busy: Boolean, glass: Boolean, dark: Boolean) {
        observer.changed(connected, selection, busy, glass, dark)
    }
}

fun MainViewController(store: CredentialStore, navigation: ReMeshNavigation): UIViewController = ComposeUIViewController {
    ReMeshApp(
        store,
        nativeTab = navigation.selection,
        resetNativeTab = { navigation.select(0) },
        onNavigationChanged = navigation::report
    ) { HttpClient(Darwin) {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 70_000; connectTimeoutMillis = 15_000 }
    } }
}
