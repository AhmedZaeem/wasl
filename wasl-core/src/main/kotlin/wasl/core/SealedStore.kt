package wasl.core

public interface SealedStore {
    public suspend fun seal(context: SealContext, plain: ByteArray): ByteArray
    public suspend fun open(context: SealContext, sealed: ByteArray): ByteArray?
}

public data class SealContext(val table: String, val rowId: String, val schema: Int) {
    init {
        require(SEPARATOR !in table && SEPARATOR !in rowId) { "A table or row name must not hold $SEPARATOR" }
    }

    public fun aad(): ByteArray =
        listOf("wasl", "1", table, rowId, schema.toString()).joinToString(SEPARATOR).encodeToByteArray()

    private companion object {
        const val SEPARATOR = "|"
    }
}
