package org.olcbox.app.update

actual fun currentUpdatePlatform(): UpdatePlatform = UpdatePlatform("ios", "arm64")

actual fun isPortableDesktopInstall(): Boolean = false
