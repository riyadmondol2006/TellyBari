package com.riyadm.tellybari.core.data.account.stalker

import com.riyadm.tellybari.core.data.ok
import com.riyadm.tellybari.core.data.status
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import java.util.Collections

/** A portal made up from the protocol as described by the open-source clients; no real portal was recorded for it. */
class FakePortal(var path: String = "/portal.php") : Dispatcher() {
    val requests: MutableList<RecordedRequest> = Collections.synchronizedList(mutableListOf())
    var mac = "00:1A:79:12:34:56"
    private var issued = 0

    /** The one token the portal accepts; a handshake replaces it. */
    @Volatile
    var token = ""

    /** Answer to a request with another token. */
    var refusal: MockResponse = ok("Authorization failed.")
    var profile = """{"id":"5","status":0,"blocked":"0","msg":""}"""

    /** User name to password: the portal asks for them when set. */
    var login: Pair<String, String>? = null
    private var loggedIn = false
    var genres = """[{"id":"*","title":"All"},{"id":"1","title":"News","censored":0},{"id":2,"title":"Night","censored":"1"}]"""
    var allChannels: () -> MockResponse = { js("""{"total_items":2,"data":[${channel(1, "One")},${channel(2, "Two")}]}""") }
    var page: (Int) -> MockResponse = { status(500) }
    var link: (String) -> MockResponse = {
        val url = "http://cdn.example/live/${it.substringAfterLast('/')}?play=${actions("create_link")}"
        js("""{"id":"1","cmd":"ffmpeg $url","error":""}""")
    }

    /** Anything that must happen before the portal answers. */
    var before: (action: String) -> MockResponse? = { null }

    fun actions(name: String): Int = synchronized(requests) { requests.count { it.url.queryParameter("action") == name } }

    fun expireToken() {
        token = "gone"
    }

    override fun dispatch(request: RecordedRequest): MockResponse {
        requests += request
        if (request.url.encodedPath != path) return status(404)
        val action = request.url.queryParameter("action").orEmpty()
        before(action)?.let { return it }
        if ("mac=$mac;" !in request.headers["Cookie"].orEmpty()) return refusal
        if (action == "handshake") return synchronized(this) {
            token = "TOKEN${++issued}"
            js("""{"token":"$token"}""")
        }
        if (request.headers["Authorization"] != "Bearer $token") return refusal
        return when (action) {
            "get_profile" -> js(if (login != null && !loggedIn) """{"status":2,"msg":""}""" else profile)
            "do_auth" -> {
                loggedIn = login == request.url.queryParameter("login") to request.url.queryParameter("password")
                js(loggedIn.toString())
            }
            "get_genres" -> js(genres)
            "get_all_channels" -> allChannels()
            "get_ordered_list" -> page(request.url.queryParameter("p")!!.toInt())
            "create_link" -> link(request.url.queryParameter("cmd")!!)
            else -> status(404)
        }
    }

    companion object {
        fun js(value: String): MockResponse = ok("""{"js":$value,"text":"generated in: 0.01s"}""")

        fun channel(id: Int, name: String, extra: String = "", cmd: String = "ffmpeg http://localhost/ch/$id"): String =
            """{"id":"$id","name":"$name","number":"$id","cmd":"$cmd","tv_genre_id":"1","use_http_tmp_link":"1",""" +
                """"use_load_balancing":"0","epg":[{"name":"x"}],"cmds":[{"url":"$cmd"}]$extra}"""
    }
}
