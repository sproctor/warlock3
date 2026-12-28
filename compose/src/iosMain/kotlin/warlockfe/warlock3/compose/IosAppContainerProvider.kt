package warlockfe.warlock3.compose

import androidx.room3.Room
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSLibraryDirectory
import platform.Foundation.NSUserDomainMask
import warlockfe.warlock3.compose.crash.CrashReporter
import warlockfe.warlock3.compose.crash.CrashReporting
import warlockfe.warlock3.compose.crash.SENTRY_DSN
import warlockfe.warlock3.compose.util.openUrl
import warlockfe.warlock3.core.client.WarlockProxy
import warlockfe.warlock3.core.prefs.PrefsDatabase
import warlockfe.warlock3.core.sge.SgeSettings
import warlockfe.warlock3.core.util.SoundPlayer
import warlockfe.warlock3.core.util.WarlockDirs

@OptIn(ExperimentalForeignApi::class)
object IosAppContainerProvider {
    private val warlockDirs: WarlockDirs by lazy {
        val fileManager = NSFileManager.defaultManager
        val documentsUrl = fileManager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first()
        val libraryUrl = fileManager.URLsForDirectory(NSLibraryDirectory, NSUserDomainMask).first()

        @Suppress("CAST_NEVER_SUCCEEDS")
        val documentsPath = (documentsUrl as platform.Foundation.NSURL).path!!

        @Suppress("CAST_NEVER_SUCCEEDS")
        val libraryPath = (libraryUrl as platform.Foundation.NSURL).path!!

        WarlockDirs(
            homeDir = documentsPath,
            configDir = "$libraryPath/Application Support/warlock",
            dataDir = "$libraryPath/Application Support/warlock",
            logDir = "$documentsPath/logs",
        )
    }

    private var crashReporter: CrashReporter = NoCrashReporter

    /** Where the Swift side sends crash reports, or empty in a build that must not send any. */
    val sentryDsn: String = SENTRY_DSN

    /**
     * Called from `iOSApp.swift` before anything else, with the Cocoa SDK behind [reporter]: the
     * Kotlin Sentry SDK can't be linked into the iOS build (see compose/build.gradle.kts), so the
     * Swift side starts and stops it, and this side decides when.
     */
    fun startCrashReporting(reporter: CrashReporter) {
        crashReporter = reporter
        crashReporting.startIfConsented()
    }

    private val crashReporting: CrashReporting by lazy {
        CrashReporting(
            configDir = warlockDirs.configDir,
            dataDir = warlockDirs.dataDir,
            fileSystem = SystemFileSystem,
            reporter = crashReporter,
        )
    }

    val appContainer: AppContainer by lazy {
        val dbDir = warlockDirs.configDir
        NSFileManager.defaultManager.createDirectoryAtPath(dbDir, true, null, null)

        // Settings that cannot be read (the database or the config files) throw
        // SettingsUnreadableException, which is left to propagate rather than started around:
        // coming up with empty settings would save them over the real ones.
        runBlocking {
            // Loads the config files, runs the DB->TOML migration and seeds default macros, on the
            // IO dispatcher.
            AppContainer.open(
                platform =
                    AppPlatform(
                        warlockDirs = warlockDirs,
                        fileSystem = SystemFileSystem,
                        soundPlayer = IosSoundPlayer(),
                        openUrl = ::openUrl,
                        warlockProxyFactory = WarlockProxy.Factory { IosProxy(it) },
                        crashReporting = crashReporting,
                    ),
                databaseDirectory = Path(dbDir),
                databaseBuilder = { filename -> Room.databaseBuilder<PrefsDatabase>(name = filename) },
            )
        }
    }

    val sgeSettings: SgeSettings by lazy {
        val simuCert =
            runBlocking {
                warlockfe.warlock3.compose.generated.resources.Res
                    .readBytes("files/simu.pem")
            }
        SgeSettings(
            host = "eaccess.play.net",
            port = 7910,
            certificate = simuCert,
            secure = true,
        )
    }
}

private object NoCrashReporter : CrashReporter {
    override fun start(onReport: (eventId: String, json: String) -> Unit) {}

    override fun stop() {}
}

private class IosSoundPlayer : SoundPlayer {
    override suspend fun playSound(filename: String): String? {
        // TODO: implement iOS sound playback
        return null
    }
}

private class IosProxy(
    command: String,
) : WarlockProxy {
    override val isAlive: Boolean = false
    override val stdOut: Flow<String> = emptyFlow()
    override val stdErr: Flow<String> = emptyFlow()

    override fun close() {}
}
