package org.olcbox.app.update

import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/**
 * The layout of an installed YourVPN desktop build (a jpackage app image):
 *
 * - `<install>/YourVPN.exe` — launcher
 * - `<install>/app/` — the jars: the application itself, the only part that changes release to release
 * - `<install>/runtime/` — the bundled JRE (~120 MB, essentially never changes)
 *
 * Delta updates patch exactly one file: the fat application jar, which carries our code AND the
 * native cores. Everything else is either identical between releases or, if it did change, reason
 * enough to fall back to the full installer — the release-time generator makes that call.
 */
internal object DesktopAppImage {

    /**
     * The jar the running app was launched from, or null when the app isn't running from an
     * installed app image (a Gradle `run`, an IDE, a `-cp` of loose classes).
     */
    fun runningJar(): Path? = runCatching {
        val source = DesktopAppImage::class.java.protectionDomain?.codeSource?.location ?: return null
        val path = Path.of(source.toURI())
        path.takeIf { it.exists() && !it.isDirectory() && it.extension.equals("jar", ignoreCase = true) }
    }.getOrNull()

    /**
     * The `app/` directory of the installed image — every jar plus `YourVPN.cfg`, i.e. everything a
     * delta update touches. Null outside an installation (a Gradle `run`, an IDE, loose classes).
     *
     * The running jar sits in it in a packaged build; the check that it is an `app/` directory next
     * to a `runtime/` one is what tells a real installation apart from a development run.
     */
    fun appDir(): Path? {
        val jar = runningJar() ?: return null
        val appDir = jar.parent ?: return null
        if (!appDir.name.equals("app", ignoreCase = true)) return null
        val installDir = appDir.parent ?: return null
        if (!installDir.resolve("runtime").isDirectory()) return null
        return appDir
    }
}

