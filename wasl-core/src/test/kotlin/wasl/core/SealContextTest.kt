package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SealContextTest {
    @Test
    fun context_is_bound_to_table_row_and_schema() {
        assertEquals("wasl|1|turns|42|3", SealContext("turns", "42", 3).aad().decodeToString())
    }

    @Test
    fun separator_in_a_name_is_refused() {
        assertFailsWith<IllegalArgumentException> { SealContext("turns|42", "x", 1) }
        assertFailsWith<IllegalArgumentException> { SealContext("turns", "42|x", 1) }
    }
}
