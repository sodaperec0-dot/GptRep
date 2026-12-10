package ru.mesh.ios

import androidx.compose.ui.window.ComposeUIViewController
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import platform.UIKit.UIViewController

fun MainViewController(store: CredentialStore): UIViewController = ComposeUIViewController {
    ReMeshApp(store) { HttpClient(Darwin) {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 70_000; connectTimeoutMillis = 15_000 }
    } }
}
