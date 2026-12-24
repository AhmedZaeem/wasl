package wasl.android

public data class WaslConfig(
    val origin: String,
    val pagePath: String = "/assets/wasl/index.html",
    val model: String,
    val siteKey: String? = null,
    val linkHosts: List<String> = emptyList(),
) {
    init {
        require(ORIGIN.matches(origin)) { "The origin must be https and a host name only" }
        require(PATH.matches(pagePath)) { "The page path must be a plain absolute path to a file" }
    }

    internal val host: String get() = origin.removePrefix("https://")
    internal val callback: String get() = origin + pagePath

    internal companion object {
        private const val NAME = "[A-Za-z0-9_-][A-Za-z0-9._-]*"
        val ORIGIN = Regex("https://[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+")
        val PATH = Regex("(/$NAME)+")
    }
}
