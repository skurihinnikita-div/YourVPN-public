package org.olcbox.app

data class AppInfo(
    val name: String,
    val version: String
)

object CurrentAppInfo {
    val value: AppInfo = AppInfo(
        name = GeneratedAppInfo.NAME,
        version = GeneratedAppInfo.VERSION
    )

    /** true на Windows-desktop (JVM); false на Android/iOS/macOS. */
    val isWindows: Boolean get() = PlatformInfo.isWindows

    val userAgent: String = "${value.name}/${value.version}"
}
