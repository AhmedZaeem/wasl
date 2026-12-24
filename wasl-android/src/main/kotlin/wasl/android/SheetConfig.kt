package wasl.android

public data class SheetConfig(
    val origin: String,
    val path: String = "/sheet",
    val browser: String? = null,
) {
    init {
        require(WaslConfig.ORIGIN.matches(origin)) { "The origin must be https and a host name only" }
        require(WaslConfig.PATH.matches(path)) { "The path must be a plain absolute path" }
    }

    internal val url: String get() = origin + path
}
