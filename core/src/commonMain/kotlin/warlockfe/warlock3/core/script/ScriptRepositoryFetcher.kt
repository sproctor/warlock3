package warlockfe.warlock3.core.script

import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import kotlinx.io.IOException
import warlockfe.warlock3.core.script.HttpMudScriptFetcher.Companion.readAtMost

/** Downloads a script repository's files. Separate from the manager so it can be tested without a server. */
fun interface ScriptRepositoryFetcher {
    /** The file at [url], or throws with a message worth showing the user; also when it is over [maxBytes]. */
    suspend fun fetch(
        url: String,
        maxBytes: Int,
    ): ByteArray
}

class HttpScriptRepositoryFetcher(
    private val httpClient: HttpClient,
) : ScriptRepositoryFetcher {
    override suspend fun fetch(
        url: String,
        maxBytes: Int,
    ): ByteArray =
        httpClient.prepareGet(url).execute { response ->
            if (!response.status.isSuccess()) throw IOException("HTTP ${response.status}")
            response.bodyAsChannel().readAtMost(maxBytes)
        }
}
