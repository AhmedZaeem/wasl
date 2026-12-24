package lgtm.core.bugs.fixed

class Cart {
    private var cents = 0L
    fun add(price: Long) { cents += price }
    fun isPaid(paid: Long): Boolean = paid == cents
}
