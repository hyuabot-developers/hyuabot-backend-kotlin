package app.hyuabot.backend.appauth

import org.springframework.beans.factory.annotation.Value
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class PlatformAppConfig(
    val minimumVersion: String,
    val latestVersion: String,
    val updateUrl: String,
)

data class AppConfigResponse(
    val android: PlatformAppConfig,
    val ios: PlatformAppConfig,
)

/**
 * Update policy for the apps. A version below `minimumVersion` must update before use;
 * one below `latestVersion` may be offered an update. Versions use the apps' `YY.MM.DD` format.
 */
@RestController
@RequestMapping("/api/v1/app")
class AppConfigController(
    @param:Value("\${app-config.android.minimum-version:00.00.00}") private val androidMinimumVersion: String,
    @param:Value("\${app-config.android.latest-version:00.00.00}") private val androidLatestVersion: String,
    @param:Value("\${app-config.android.update-url:}") private val androidUpdateUrl: String,
    @param:Value("\${app-config.ios.minimum-version:00.00.00}") private val iosMinimumVersion: String,
    @param:Value("\${app-config.ios.latest-version:00.00.00}") private val iosLatestVersion: String,
    @param:Value("\${app-config.ios.update-url:}") private val iosUpdateUrl: String,
) {
    @GetMapping("/config")
    fun config(): AppConfigResponse =
        AppConfigResponse(
            android = PlatformAppConfig(androidMinimumVersion, androidLatestVersion, androidUpdateUrl),
            ios = PlatformAppConfig(iosMinimumVersion, iosLatestVersion, iosUpdateUrl),
        )
}
