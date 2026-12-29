import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import warlockfe.warlock3.core.sge.AutoConnectResult
import warlockfe.warlock3.core.sge.ConnectionProxySettings
import warlockfe.warlock3.core.sge.SgeEvent
import warlockfe.warlock3.core.sge.SgeSettings
import warlockfe.warlock3.core.sge.StoredConnection
import warlockfe.warlock3.wrayth.network.SgeClientImpl
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.Collections
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The login client against a server on loopback that answers as the real one does: with no newline
 * after a response, or anything else to say that it is over.
 */
class SgeClientTests {
    private val server = ServerSocket(0)

    @AfterTest
    fun tearDown() = server.close()

    private val settings get() = SgeSettings("127.0.0.1", server.localPort, ByteArray(0), secure = false)

    /** Answers each command with the response for its letter, sent in the pieces given. */
    private fun serve(responses: Map<Char, List<String>>) {
        thread(isDaemon = true) {
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    socket.use {
                        it.tcpNoDelay = true
                        val commands = it.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        while (true) {
                            val command = commands.readLine() ?: break
                            for (piece in responses[command.first()] ?: listOf("?")) {
                                it.getOutputStream().write(piece.toByteArray())
                                Thread.sleep(20)
                            }
                        }
                    }
                }
            }
        }
    }

    private val hash = "x".repeat(32)

    private val connection =
        StoredConnection(
            id = "1",
            name = "Tholan",
            username = "bob",
            password = "secret",
            character = "Tholan",
            code = "GS3",
            proxySettings = ConnectionProxySettings.NONE,
        )

    @Test
    fun aGameListThatArrivesInPiecesIsReadWhole() =
        runBlocking {
            serve(mapOf('K' to listOf(hash), 'M' to listOf("M\tDR\tDragonRealms\tGS3\tGem", "Stone IV\tGSX\tGem", "Stone IV Platinum")))
            val client = SgeClientImpl(Dispatchers.IO)
            assertTrue(client.connect(settings))
            val event = async(start = CoroutineStart.UNDISPATCHED) { client.eventFlow.first() }

            client.requestGameList()

            val games = assertIs<SgeEvent.SgeGamesReadyEvent>(withTimeout(10.seconds) { event.await() }).games
            assertEquals(listOf("DragonRealms", "GemStone IV", "GemStone IV Platinum"), games.map { it.title })
            client.close()
        }

    @Test
    fun aLoginWorksWithEveryResponseInPieces() =
        runBlocking {
            serve(
                mapOf(
                    'K' to hash.chunked(20),
                    'A' to listOf("A\tBOB\tKE", "Y\tabc\tBob"),
                    'G' to listOf("G\tGemStone", " IV\tNORMAL"),
                    'C' to listOf("C\t1\t1\t0\t0\tW_1\tTho", "lan"),
                    'L' to listOf("L\tOK\tGAMEHOST=game.example\tGAMEPORT=10", "024\tKEY=abc", "def"),
                ),
            )
            val client = SgeClientImpl(Dispatchers.IO)

            val result = client.autoConnect(settings, connection)

            val credentials = assertIs<AutoConnectResult.Success>(result, result.toString()).credentials
            assertEquals("game.example", credentials.host)
            assertEquals(10024, credentials.port)
            assertEquals("abcdef", credentials.key)
            client.close()
        }

    @Test
    fun aLoginIsLoggedWithoutTheAccountOrTheKey() {
        val logged = Collections.synchronizedList(mutableListOf<String>())
        val writer =
            object : LogWriter() {
                override fun log(
                    severity: Severity,
                    message: String,
                    tag: String,
                    throwable: Throwable?,
                ) {
                    logged += message
                }
            }
        // Kermit's logger is process-wide state, so put it back as it was.
        val previousWriters = Logger.mutableConfig.logWriterList
        val previousSeverity = Logger.mutableConfig.minSeverity
        Logger.setLogWriters(writer)
        Logger.setMinSeverity(Severity.Verbose)
        try {
            runBlocking {
                serve(
                    mapOf(
                        'K' to listOf(hash),
                        'A' to listOf("A\tBOB\tKEY\tabcdef\tRobert"),
                        'G' to listOf("G\tGemStone IV\tNORMAL"),
                        'C' to listOf("C\t1\t1\t0\t0\tW_1\tTholan"),
                        'L' to listOf("L\tOK\tGAMEHOST=game.example\tGAMEPORT=10024\tKEY=abcdef"),
                    ),
                )
                val client = SgeClientImpl(Dispatchers.IO)
                assertIs<AutoConnectResult.Success>(client.autoConnect(settings, connection))
                client.close()
            }
        } finally {
            Logger.mutableConfig.logWriterList = previousWriters
            Logger.mutableConfig.minSeverity = previousSeverity
        }

        assertContains(logged, "SGE receive: A KEY")
        assertContains(logged, "SGE receive: L OK")
        assertContains(logged, "SGE send: login")
        val scrambledPassword = "secret".map { (('x'.code xor (it.code - 32)) + 32).toChar() }.joinToString("")
        for (secret in listOf("bob", "robert", "abcdef", scrambledPassword)) {
            assertTrue(logged.none { it.contains(secret, ignoreCase = true) }, "logged $secret: $logged")
        }
    }

    @Test
    fun closingReleasesTheSelector() =
        runBlocking {
            // Linux only: each open selector is an epoll descriptor.
            val descriptors = File("/proc/self/fd")
            assumeTrue(descriptors.isDirectory)

            fun selectors() =
                descriptors.listFiles().orEmpty().count {
                    runCatching { Files.readSymbolicLink(it.toPath()).toString() }.getOrNull() == "anon_inode:[eventpoll]"
                }
            serve(mapOf('K' to listOf(hash)))
            val before = selectors()

            repeat(5) {
                val client = SgeClientImpl(Dispatchers.IO)
                assertTrue(client.connect(settings))
                client.close()
            }

            withTimeout(10.seconds) {
                while (selectors() > before) delay(20.milliseconds)
            }
        }
}
