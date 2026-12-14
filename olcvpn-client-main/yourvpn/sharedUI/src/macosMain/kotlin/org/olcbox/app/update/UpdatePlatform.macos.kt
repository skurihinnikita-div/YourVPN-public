package org.olcbox.app.update

actual fun currentUpdatePlatform(): UpdatePlatform = UpdatePlatform("macos", "arm64")

actual fun isPortableDesktopInstall(): Boolean = false
