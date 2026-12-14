package org.olcbox.app

actual object PlatformInfo {
    actual val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().lowercase().contains("win")
}
