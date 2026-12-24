package lgtm.core.bugs.broken

class Cart {
    private var total = 0.0
    fun add(price: Double) { total += price }
    fun isPaid(paid: Double): Boolean = paid == total
}
