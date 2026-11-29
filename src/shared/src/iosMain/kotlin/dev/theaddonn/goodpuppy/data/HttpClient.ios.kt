package dev.theaddonn.goodpuppy.data

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData

actual fun httpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Darwin) {
    engine {
        configureSession {
            // Always ask the server, and keep no copy of anyone's data or cookies on disk.
            requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
            URLCache = null
            HTTPShouldSetCookies = false
            HTTPCookieStorage = null
        }
    }
    config()
}
