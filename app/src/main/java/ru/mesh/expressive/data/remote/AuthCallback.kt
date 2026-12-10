package ru.mesh.expressive.data.remote

import android.net.Uri

internal enum class AuthCallback { MOSCOW, COLLEGE, REGIONAL, GOSUSLUGI }

internal fun authCallback(uri: Uri): AuthCallback? {
    if (!uri.isHierarchical || uri.userInfo != null || uri.port != -1 ||
        !uri.path.isNullOrEmpty() && uri.path != "/" || uri.fragment != null) return null
    val host = uri.host?.lowercase()
    return when (uri.scheme) {
        "dnevnik-mes" -> when (host) {
            "oauth2redirect" -> AuthCallback.MOSCOW
            "authregionredirect", "oauth2redirect-region" -> AuthCallback.REGIONAL
            else -> null
        }
        "dnevnik-myschool" -> AuthCallback.REGIONAL.takeIf {
            host == "authregionredirect" || host == "oauth2redirect-region"
        }
        "diary-po" -> AuthCallback.COLLEGE.takeIf { host == "oauth2redirect" }
        "gosuslugi-school" -> AuthCallback.GOSUSLUGI.takeIf { host == "delegatedauth" }
        else -> null
    }
}
