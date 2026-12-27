package warlockfe.warlock3.compose.ui.sge

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import warlockfe.warlock3.compose.deleteTestDir
import warlockfe.warlock3.compose.model.GameState
import warlockfe.warlock3.compose.testAppContainer
import warlockfe.warlock3.core.sge.AutoConnectResult
import warlockfe.warlock3.core.sge.SgeClient
import warlockfe.warlock3.core.sge.SgeClientFactory
import warlockfe.warlock3.core.sge.SgeError
import warlockfe.warlock3.core.sge.SgeEvent
import warlockfe.warlock3.core.sge.SgeSettings
import warlockfe.warlock3.core.sge.StoredConnection
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SgeViewModelTest {
    private lateinit var dir: java.nio.file.Path

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("sge-view-model-test")
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        deleteTestDir(dir)
    }

    @Test
    fun thereIsNoStepBackFromAFailedConnection() =
        runTest {
            val viewModel = viewModel(FakeSgeClient(connects = false))
            testScheduler.advanceUntilIdle()

            assertEquals(SgeViewState.SgeError("Failed to connect to server"), viewModel.state.value)
            assertFalse(viewModel.goBack())
        }

    @Test
    fun aLaterErrorStepsBackToTheAccounts() =
        runTest {
            val client = FakeSgeClient(connects = true)
            val viewModel = viewModel(client)
            testScheduler.advanceUntilIdle()
            client.events.emit(SgeEvent.SgeErrorEvent(SgeError.INVALID_PASSWORD))
            testScheduler.advanceUntilIdle()

            assertEquals(SgeViewState.SgeError("Invalid password"), viewModel.state.value)
            assertTrue(viewModel.goBack())
            assertEquals(SgeViewState.SgeAccountSelector, viewModel.state.value)
        }

    private suspend fun TestScope.viewModel(client: SgeClient): SgeViewModel {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val container = testAppContainer(dir, dispatcher)
        val gameState = GameState()
        return SgeViewModel(
            gameState = gameState,
            settings = SgeSettings(host = "localhost", port = 0, certificate = ByteArray(0), secure = false),
            clientSettingRepository = container.clientSettings,
            accountRepository = container.accountRepository,
            connectionRepository = container.connectionRepository,
            sgeClientFactory =
                object : SgeClientFactory {
                    override fun create() = client
                },
            connectToGameUseCase = container.connectToGameUseCase,
            gameStarter = container.gameViewModelFactory.starter(gameState),
        )
    }
}

private class FakeSgeClient(
    private val connects: Boolean,
) : SgeClient {
    val events = MutableSharedFlow<SgeEvent>()
    override val eventFlow: SharedFlow<SgeEvent> = events

    override suspend fun connect(settings: SgeSettings) = connects

    override suspend fun login(
        username: String,
        password: String,
    ) = Unit

    override suspend fun requestGameList() = Unit

    override suspend fun requestCharacterList() = Unit

    override suspend fun selectGame(gameCode: String) = Unit

    override suspend fun selectCharacter(characterCode: String) = Unit

    override suspend fun autoConnect(
        settings: SgeSettings,
        connection: StoredConnection,
    ): AutoConnectResult = AutoConnectResult.Failure("not used")

    override fun close() = Unit
}
