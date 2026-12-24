package lgtm.core.bugs.fixed

class Pager<T>(private val items: List<T>, private val size: Int) {
    val pageCount: Int
        get() = (items.size + size - 1) / size

    fun all(): List<T> = (1..pageCount).flatMap(::page)

    fun page(number: Int): List<T> {
        val offset = (number - 1) * size
        return items.drop(offset).take(size)
    }
}
