package com.andreschardong.moneymonkey.ui

import com.andreschardong.moneymonkey.data.ApiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import java.util.concurrent.CopyOnWriteArrayList

/** A request that changed something: what was sent where. */
data class Sent(val method: String, val path: String, val body: String)

/**
 * A stand-in for the Money Monkey server that answers by path, since a screen asks for several things at once
 * and in no fixed order. A path with no answer set gets a 404.
 */
class FakeServer : AutoCloseable {
    private val server = MockWebServer()
    private val answers = mutableMapOf<String, MockResponse>()

    /** Every path asked for, in the order the requests arrived. */
    val requests = CopyOnWriteArrayList<String>()

    /** Everything but the GETs, in the order they arrived. */
    val sent = CopyOnWriteArrayList<Sent>()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request.target
                if (request.method != "GET") sent += Sent(request.method, request.target, request.body?.utf8().orEmpty())
                return synchronized(answers) { answers["${request.method} ${request.target}"] ?: answers[request.target] }
                    ?: MockResponse.Builder().code(404).build()
            }
        }
        server.start()
    }

    /** One client for the whole test, so what it counts as written is seen by every view model under test. */
    val api: ApiClient by lazy { ApiClient(OkHttpClient(), server.url("/")) }

    /** [path] may start with a method ("PUT /api/x") to answer only that; otherwise every method gets [body]. */
    fun answer(path: String, body: String, status: Int = 200) {
        synchronized(answers) { answers[path] = MockResponse.Builder().code(status).body(body).build() }
    }

    /** Cuts the connection for [path], which is what having no network looks like to the app. */
    fun dropConnection(path: String) {
        synchronized(answers) { answers[path] = MockResponse.Builder().onResponseStart(mockwebserver3.SocketEffect.ShutdownConnection).build() }
    }

    fun requestsFor(path: String): Int = requests.count { it == path }

    override fun close() = server.close()
}

/** Waits for a load to finish, whichever way it went. */
suspend fun <T> StateFlow<LoadState<T>>.settled(): LoadState<T> =
    first { it is LoadState.Failed || (it is LoadState.Loaded && !it.refreshing) }

/** Waits until a form or a list is in the state the test is about. */
suspend fun <T> Flow<T>.until(condition: (T) -> Boolean): T = first(condition)
