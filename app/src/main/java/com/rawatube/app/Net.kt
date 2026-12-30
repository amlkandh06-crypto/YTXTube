package com.rawatube.app

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.util.concurrent.TimeUnit


object Net {

    const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    val client: OkHttpClient by lazy {
        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 24
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            // Bound a whole call so a wedged request can never spin forever (#49/#52/#43).
            .callTimeout(45, TimeUnit.SECONDS)
            .connectionPool(okhttp3.ConnectionPool(32, 5, TimeUnit.MINUTES))
            // Retry idempotent requests on transient network errors / 5xx with
            // backoff, so a single dropped packet no longer fails a whole load.
            // 429 is left alone: NewPipeDownloader maps it to ReCaptchaException.
            // Retry idempotent requests once on a transient failure or 5xx. No sleeping
            // here: an interceptor runs on a dispatcher thread, and blocking it for
            // backoff starves every other request sharing the pool.
            .addInterceptor { chain ->
                val request = chain.request()
                val idempotent = request.method == "GET" || request.method == "HEAD"
                val first = chain.proceed(request)
                if (!idempotent || first.code < 500) return@addInterceptor first
                first.close()
                chain.proceed(request)
            }
            .build()
    }


    /**
     * True when the current connection is metered (mobile data), which is when a download
     * has to ask before it spends the user's data. Unknown reads as unmetered: a null
     * capability list means there is no usable network, and a download would fail anyway.
     */
    fun isMetered(): Boolean = runCatching {
        val context = RawaTubeApplication.appContext
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
            ?: return@runCatching false
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return@runCatching false
        !caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(false)

    @Volatile private var mediaHost: String? = null

    fun noteMediaHost(url: String?) {
        url?.toHttpUrlOrNull()?.host?.let { mediaHost = it }
    }

    




    fun prewarmMediaConnection() {
        val host = mediaHost ?: return
        val request = okhttp3.Request.Builder().url("https://$host/generate_204").head().header("User-Agent", USER_AGENT).build()
        client.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {}
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) = response.close()
        })
    }
}


class NewPipeDownloader private constructor(private val client: OkHttpClient) : Downloader() {

    override fun execute(request: Request): Response {
        val langCode = runCatching { LanguageSettings.effectiveLanguageCode() }.getOrNull() ?: "en"
        val countryCode = runCatching { LanguageSettings.effectiveCountryCode() }.getOrNull() ?: "US"
        val isYouTube = request.url().contains("youtube.com") || request.url().contains("youtubei")

        // Set hl/gl on the parsed request body instead of rewriting the JSON as text:
        // string surgery silently stops working the moment YouTube changes its formatting.
        var sendData = request.dataToSend()
        if (sendData != null && isYouTube && langCode.isNotEmpty()) {
            val raw = String(sendData, Charsets.UTF_8)
            if (raw.contains("\"client\"")) {
                sendData = runCatching {
                    val json = org.json.JSONObject(raw)
                    val context = json.optJSONObject("context")
                    val client = context?.optJSONObject("client")
                    if (client != null) {
                        client.put("hl", langCode)
                        client.put("gl", countryCode)
                        json.toString().toByteArray(Charsets.UTF_8)
                    } else {
                        sendData
                    }
                }.getOrDefault(sendData)
            }
        }
        val body = sendData?.toRequestBody()

        var targetUrl = request.url()
        if (isYouTube && langCode.isNotEmpty()) {
            val httpUrl = targetUrl.toHttpUrlOrNull()
            if (httpUrl != null) {
                targetUrl = httpUrl.newBuilder()
                    .removeAllQueryParameters("hl")
                    .addQueryParameter("hl", langCode)
                    .removeAllQueryParameters("gl")
                    .addQueryParameter("gl", countryCode)
                    .build().toString()
            }
        }

        val builder = okhttp3.Request.Builder()
            .method(request.httpMethod(), body)
            .url(targetUrl)
            .addHeader("User-Agent", Net.USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }

        builder.removeHeader("Accept-Language")
        builder.addHeader("Accept-Language", "$langCode-$countryCode,$langCode;q=0.9,en-US;q=0.8,en;q=0.7")

        val existingCookie = request.headers()["Cookie"]?.firstOrNull() ?: ""
        val prefCookie = "PREF=hl=$langCode&gl=$countryCode"
        val mergedCookie = buildString {
            if (Account.signedIn) {
                val acctCookies = Account.cookieHeader()
                if (acctCookies.isNotEmpty()) append(acctCookies).append("; ")
            }
            if (existingCookie.isNotEmpty()) append(existingCookie).append("; ")
            if (!contains("PREF=")) append(prefCookie)
        }.trim().removeSuffix(";")

        if (mergedCookie.isNotEmpty()) {
            builder.removeHeader("Cookie")
            builder.addHeader("Cookie", mergedCookie)
        }

        if (isYouTube && Account.signedIn) {
            val auth = Account.authorization()
            if (auth != null && !request.headers().containsKey("Authorization")) {
                builder.addHeader("Authorization", auth)
            }
        }
        client.newCall(builder.build()).execute().use { response ->

            if (response.code == 429) throw ReCaptchaException("reCaptcha challenge requested", request.url())
            val text = response.body?.string()
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                if (PlayerFallback.handles(request.url())) PlayerFallback.substitute(request.url(), request.dataToSend(), text) else text,
                response.request.url.toString(),
            )
        }
    }

    companion object {
        val instance: NewPipeDownloader by lazy { NewPipeDownloader(Net.client) }
    }
}
