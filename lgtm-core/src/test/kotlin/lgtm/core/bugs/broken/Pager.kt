package lgtm.core.bugs.broken

class Pager<T>(private val items: List<T>, private val size: Int) {
    val pageCount: Int
        get() = (items.size + size - 1) / size

    fun all(): List<T> = (1..pageCount).flatMap(::page)

    fun page(number: Int): List<T> {
        val offset = number * size
        return items.drop(offset).take(size)
    }
}
