package com.andreschardong.moneymonkey.ui

import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.PortfolioRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A stand-in for the Money Monkey server that answers by path, since a screen asks for several things at once
 * and in no fixed order. A path with no answer set gets a 404.
 */
class FakeServer : AutoCloseable {
    private val server = MockWebServer()
    private val answers = mutableMapOf<String, MockResponse>()

    /** Every path asked for, in the order the requests arrived. */
    val requests = CopyOnWriteArrayList<String>()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request.target
                return synchronized(answers) { answers[request.target] } ?: MockResponse.Builder().code(404).build()
            }
        }
        server.start()
    }

    val repository: PortfolioRepository get() = PortfolioRepository(ApiClient(OkHttpClient(), server.url("/")))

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
