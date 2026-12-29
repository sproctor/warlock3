package warlockfe.warlock3.wrayth.network

import co.touchlab.kermit.Logger
import io.ktor.network.selector.SelectorManager
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.ClosedWriteChannelException
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.readFully
import io.ktor.utils.io.writeByteArray
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import warlockfe.warlock3.core.network.openPlainSocket
import warlockfe.warlock3.core.network.openTLSSocket
import warlockfe.warlock3.core.sge.AutoConnectResult
import warlockfe.warlock3.core.sge.SgeCharacter
import warlockfe.warlock3.core.sge.SgeClient
import warlockfe.warlock3.core.sge.SgeError
import warlockfe.warlock3.core.sge.SgeEvent
import warlockfe.warlock3.core.sge.SgeGame
import warlockfe.warlock3.core.sge.SgeSettings
import warlockfe.warlock3.core.sge.SimuGameCredentials
import warlockfe.warlock3.core.sge.StoredConnection
import warlockfe.warlock3.core.util.decodeWindows1252
import warlockfe.warlock3.core.util.encodeWindows1252
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val PASSWORD_HASH_LENGTH = 32

// How long the server has to be silent before what it has sent so far counts as a whole response.
private val RESPONSE_GAP = 100.milliseconds

class SgeClientImpl(
    private val ioDispatcher: CoroutineDispatcher,
) : SgeClient {
    private val logger = Logger.withTag("SgeClient")
    private val selectorManager = SelectorManager()
    private var closeConnection: (() -> Unit)? = null
    private lateinit var receiveChannel: ByteReadChannel
    private lateinit var sendChannel: ByteWriteChannel
    private val _eventFlow = MutableSharedFlow<SgeEvent>()
    override val eventFlow = _eventFlow.asSharedFlow()
    private val buffer = ByteArray(8192)
    private val passwordHash: ByteArray = ByteArray(PASSWORD_HASH_LENGTH)
    private var username: String? = null
    private var secure: Boolean = true

    private val tlsExceptionHandler =
        CoroutineExceptionHandler { _, throwable ->
            if (throwable is ClosedWriteChannelException) {
                logger.d { "TLS channel closed during handshake: ${throwable.message}" }
            } else {
                logger.e(throwable) { "Unexpected TLS error" }
            }
            if (!_eventFlow.tryEmit(SgeEvent.SgeErrorEvent(SgeError.UNKNOWN_ERROR))) {
                logger.e { "Failed to emit SgeErrorEvent" }
            }
        }
    private val scope = CoroutineScope(ioDispatcher + SupervisorJob() + tlsExceptionHandler)

    override suspend fun connect(settings: SgeSettings): Boolean {
        secure = settings.secure
        return withContext(ioDispatcher) {
            try {
                logger.d { "connecting..." }
                if (secure) {
                    val conn =
                        openTLSSocket(
                            selectorManager = selectorManager,
                            host = settings.host,
                            port = settings.port,
                            certificate = settings.certificate,
                            coroutineContext = scope.coroutineContext,
                        )
                    receiveChannel = conn.readChannel
                    sendChannel = conn.writeChannel
                    closeConnection = conn.close
                } else {
                    val conn =
                        openPlainSocket(
                            selectorManager = selectorManager,
                            host = settings.host,
                            port = settings.port,
                            coroutineContext = scope.coroutineContext,
                        )
                    receiveChannel = conn.readChannel
                    sendChannel = conn.writeChannel
                    closeConnection = conn.close
                }

                // request password hash
                send("K\n")

                receiveChannel.readFully(passwordHash)

                scope.launch {
                    try {
                        while (true) {
                            val response = readResponse()
                            if (response != null) {
                                handleData(response)
                            } else {
                                break
                            }
                        }
                    } catch (e: IOException) {
                        logger.d { "SGE exception: ${e.message}" }
                        _eventFlow.emit(SgeEvent.SgeErrorEvent(SgeError.UNKNOWN_ERROR))
                    } finally {
                        logger.d { "Closing connection" }
                        closeConnection?.invoke()
                    }
                }
                true
            } catch (e: Exception) {
                logger.d(e) { "SGE exception: ${e.message}" }
                false
            }
        }
    }

    private suspend fun handleData(line: String) {
        logger.d { "SGE receive: ${line.forLog()}" }

        when (val response = parseServerResponse(line)) {
            is SgeResponse.SgeErrorResponse -> {
                _eventFlow.emit(SgeEvent.SgeErrorEvent(response.error))
            }

            SgeResponse.SgeLoginSucceededResponse -> {
                _eventFlow.emit(SgeEvent.SgeLoginSucceededEvent)
            }

            is SgeResponse.SgeGameListResponse -> {
                _eventFlow.emit(
                    SgeEvent.SgeGamesReadyEvent(
                        response.games,
                    ),
                )
            }

            SgeResponse.SgeGameDetailsResponse -> {
                _eventFlow.emit(SgeEvent.SgeGameSelectedEvent)
            }

            is SgeResponse.SgeCharacterListResponse -> {
                _eventFlow.emit(
                    SgeEvent.SgeCharactersReadyEvent(
                        response.characters,
                    ),
                )
            }

            is SgeResponse.SgeReadyToPlayResponse -> {
                closeConnection?.invoke()
                closeConnection = null
                val properties = response.properties
                val credentials =
                    SimuGameCredentials(
                        host = properties["GAMEHOST"]!!,
                        port = properties["GAMEPORT"]!!.toInt(),
                        key = properties["KEY"]!!,
                    )
                _eventFlow.emit(SgeEvent.SgeReadyToPlayEvent(credentials))
            }

            SgeResponse.SgeUnrecognizedResponse -> {
                // Don't leave the login flow waiting on data we can't interpret; report it.
                logger.w { "Unrecognized SGE response, treating as error: ${line.forLog()}" }
                _eventFlow.emit(SgeEvent.SgeErrorEvent(SgeError.UNKNOWN_ERROR))
            }
        }
    }

    private fun parseServerResponse(line: String): SgeResponse =
        when (line[0]) {
            'A' -> parseLoginResponse(line)

            'M' -> parseGameList(line)

            // We're ignoring the details. Some might be interesting if your account is deactivated
            'G' -> SgeResponse.SgeGameDetailsResponse

            'C' -> parseCharacterList(line)

            'L' -> parseReadyToPlay(line)

            // The server replies with a bare "?" when it cannot parse the command we sent
            // (e.g. a malformed login). Surface it as an error instead of waiting for a timeout.
            '?' -> SgeResponse.SgeErrorResponse(SgeError.UNKNOWN_ERROR)

            else -> SgeResponse.SgeUnrecognizedResponse
        }

    private fun parseLoginResponse(line: String): SgeResponse {
        val tokens = line.split('\t')
        return when {
            tokens.size < 3 -> SgeResponse.SgeErrorResponse(SgeError.UNKNOWN_ERROR)
            tokens[2] == "PASSWORD" -> SgeResponse.SgeErrorResponse(SgeError.INVALID_PASSWORD)
            tokens[2] == "REJECT" -> SgeResponse.SgeErrorResponse(SgeError.ACCOUNT_REJECTED)
            tokens[2] == "NORECORD" -> SgeResponse.SgeErrorResponse(SgeError.INVALID_ACCOUNT)
            tokens[1].equals(username, true) -> SgeResponse.SgeLoginSucceededResponse
            else -> SgeResponse.SgeErrorResponse(SgeError.UNKNOWN_ERROR)
        }
    }

    private fun parseGameList(line: String): SgeResponse {
        val games = ArrayList<SgeGame>()
        // tab delineated list of games, dropping the M
        val tokens = line.split("\t").drop(1)
        for (i in 1 until tokens.size step 2) {
            val gameCode = tokens[i - 1]
            val gameName = tokens[i]
            games.add(SgeGame(gameName, gameCode, null))
        }
        return SgeResponse.SgeGameListResponse(games)
    }

    private fun parseCharacterList(line: String): SgeResponse {
        val characters = ArrayList<SgeCharacter>()
        val tokens = line.split("\t").drop(5)
        for (i in 1 until tokens.size step 2) {
            characters.add(SgeCharacter(tokens[i], tokens[i - 1]))
        }
        return SgeResponse.SgeCharacterListResponse(characters)
    }

    private fun parseReadyToPlay(line: String): SgeResponse {
        // status\tproperties
        val tokens = line.split("\t")
        return when (tokens[1]) {
            "OK" -> {
                val properties = mutableMapOf<String, String>()
                for (element in tokens.drop(2)) {
                    val property = element.split("=")
                    properties[property[0]] = property[1]
                }
                SgeResponse.SgeReadyToPlayResponse(properties)
            }

            "PROBLEM" -> {
                SgeResponse.SgeErrorResponse(SgeError.ACCOUNT_EXPIRED)
            }

            else -> {
                SgeResponse.SgeErrorResponse(SgeError.UNKNOWN_ERROR)
            }
        }
    }

    /**
     * The server's next response, or null once it has closed the connection.
     *
     * Nothing marks where a response ends: the server sends no newline after it, and no length
     * before it. One read is not it either, since a long list can arrive in pieces. But the server
     * only speaks when spoken to, so a response is over once nothing more follows it.
     */
    private suspend fun readResponse(): String? {
        val response = StringBuilder()
        do {
            val length = receiveChannel.readAvailable(buffer)
            if (length <= 0) break
            response.append(buffer.decodeWindows1252(0, length))
        } while (moreFollows())
        return response.toString().ifEmpty { null }
    }

    private suspend fun moreFollows(): Boolean =
        try {
            // Only the wait is timed, not the read, so a timeout cannot drop data already taken.
            withTimeoutOrNull(RESPONSE_GAP) { receiveChannel.awaitContent() } ?: false
        } catch (e: IOException) {
            // The response came before the connection failed, so it still counts.
            logger.d { "SGE connection failed after a response: ${e.message}" }
            false
        }

    private suspend fun send(string: String) {
        withContext(ioDispatcher) {
            logger.d { "SGE send: $string" }
            sendChannel.writeByteArray(string.encodeWindows1252())
        }
    }

    private suspend fun sendLogin(bytes: ByteArray) {
        withContext(ioDispatcher) {
            // Not what is in it: the account and its password, which is only lightly scrambled.
            logger.d { "SGE send: login" }
            sendChannel.writeByteArray(bytes)
        }
    }

    override suspend fun login(
        username: String,
        password: String,
    ) {
        this@SgeClientImpl.username = username
        if (password.isEmpty()) {
            // An empty password produces a malformed "A\t<user>\t\n" command that the server
            // rejects with "?". Fail up front with a clear error instead of sending it.
            logger.w { "Refusing to log in with an empty password" }
            _eventFlow.emit(SgeEvent.SgeErrorEvent(SgeError.INVALID_PASSWORD))
            return
        }
        val encryptedPassword = encryptPassword(password.encodeWindows1252())
        val output = "A\t$username\t".encodeWindows1252() + encryptedPassword + '\n'.code.toByte()
        sendLogin(output)
    }

    private fun encryptPassword(password: ByteArray): ByteArray {
        val length = min(password.size, passwordHash.size)
        return ByteArray(length) { n ->
            ((passwordHash[n].toInt() xor (password[n].toInt() - 32)) + 32).toByte()
        }
    }

    override suspend fun requestGameList() {
        // request game list
        send("M\n")
    }

    override suspend fun requestCharacterList() {
        send("C\n")
    }

    override suspend fun selectGame(gameCode: String) {
        send("G\t${gameCode}\n")
    }

    override suspend fun selectCharacter(characterCode: String) {
        send("L\t${characterCode}\tSTORM\n")
    }

    override fun close() {
        closeConnection?.invoke()
        closeConnection = null
        scope.cancel()
        selectorManager.close()
    }

    override suspend fun autoConnect(
        settings: SgeSettings,
        connection: StoredConnection,
    ): AutoConnectResult {
        val password = connection.password
        if (password.isNullOrEmpty()) {
            logger.e { "No password stored for ${connection.username}; cannot auto-connect" }
            return AutoConnectResult.Failure("No password saved for ${connection.username}")
        }
        if (!connect(settings)) {
            logger.e { "Unable to connect to server" }
            return AutoConnectResult.Failure("Could not connect to SGE")
        }

        // Drive the login as one continuous collection rather than re-subscribing per step. eventFlow
        // has no replay or buffer, so a response that arrived in the gap between two eventFlow.first()
        // subscriptions was dropped, and the next step then waited out the whole timeout. A single
        // uninterrupted collector always has a subscriber present (the read loop's emits rendezvous
        // with it instead of being dropped), and sending the login from onSubscription guarantees we
        // are subscribed before the first response can come back. Each step returns null to keep
        // collecting; the first non-null result completes the flow.
        return withTimeoutOrNull(30.seconds) {
            eventFlow
                .onSubscription {
                    login(username = connection.username, password = password)
                }.mapNotNull { event ->
                    when (event) {
                        is SgeEvent.SgeLoginSucceededEvent -> {
                            selectGame(connection.code)
                            null
                        }

                        is SgeEvent.SgeGameSelectedEvent -> {
                            requestCharacterList()
                            null
                        }

                        is SgeEvent.SgeCharactersReadyEvent -> {
                            val sgeCharacter =
                                event.characters.firstOrNull { it.name.equals(connection.character, true) }
                            if (sgeCharacter == null) {
                                AutoConnectResult.Failure("Could not find character: ${connection.character}")
                            } else {
                                selectCharacter(sgeCharacter.code)
                                null
                            }
                        }

                        is SgeEvent.SgeReadyToPlayEvent -> {
                            AutoConnectResult.Success(event.credentials)
                        }

                        is SgeEvent.SgeErrorEvent -> {
                            AutoConnectResult.Failure("Error code (${event.errorCode})")
                        }

                        else -> {
                            logger.i { "Unrecognized event: $event" }
                            null
                        }
                    }
                }.first()
        } ?: AutoConnectResult.Failure("Timed out waiting for SGE response")
    }
}

sealed class SgeResponse {
    data object SgeLoginSucceededResponse : SgeResponse()

    data class SgeGameListResponse(
        val games: List<SgeGame>,
    ) : SgeResponse()

    data object SgeGameDetailsResponse : SgeResponse()

    data class SgeCharacterListResponse(
        val characters: List<SgeCharacter>,
    ) : SgeResponse()

    data class SgeReadyToPlayResponse(
        val properties: Map<String, String>,
    ) : SgeResponse()

    data object SgeUnrecognizedResponse : SgeResponse()

    data class SgeErrorResponse(
        val error: SgeError,
    ) : SgeResponse()
}

/**
 * This server response as it may be logged. The replies to a login and to picking a character say
 * how it went, but leave out what else they hold: the account, and the key that starts the game.
 * One we don't recognize could be the rest of either, so only its length is given.
 */
private fun String.forLog(): String =
    when (substringBefore('\t')) {
        "A" -> "A ${split('\t').getOrNull(2)}"
        "L" -> "L ${split('\t').getOrNull(1)}"
        "M", "G", "C", "?" -> this
        else -> "$length unrecognized characters"
    }
