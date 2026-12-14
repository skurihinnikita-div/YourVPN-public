package org.olcbox.app

/**
 * Платформенная информация, недоступная в common-коде без expect/actual.
 *  - [isWindows] — true только на JVM-desktop под Windows.
 */
expect object PlatformInfo {
    val isWindows: Boolean
}
