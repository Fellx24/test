package com.amurcanov.tgwsproxy

internal data class YouTubeProbeEndpoint(
    val host: String,
    val httpPath: String = "/",
    val port: Int = 443
)

internal data class YouTubeProbeAttempt(
    val endpoint: YouTubeProbeEndpoint,
    val tlsProtocol: String?
)

/** YouTube destinations and TLS variants tested for each automatic bypass profile. */
internal object YouTubeProbePlan {
    val endpoints = listOf(
        YouTubeProbeEndpoint("www.youtube.com"),
        YouTubeProbeEndpoint("youtu.be"),
        YouTubeProbeEndpoint("redirector.googlevideo.com", "/videoplayback"),
        YouTubeProbeEndpoint("youtubei.googleapis.com"),
        YouTubeProbeEndpoint("jnn-pa.googleapis.com"),
        YouTubeProbeEndpoint("i.ytimg.com"),
        YouTubeProbeEndpoint("www.youtubekids.com"),
        YouTubeProbeEndpoint("music.youtube.com")
    )

    /** Null negotiates the platform default; explicit versions mirror Flowseal's TLS checks. */
    val tlsProtocols = listOf<String?>(null, "TLSv1.2", "TLSv1.3")

    val attempts = endpoints.flatMap { endpoint ->
        tlsProtocols.map { tlsProtocol -> YouTubeProbeAttempt(endpoint, tlsProtocol) }
    }
}
