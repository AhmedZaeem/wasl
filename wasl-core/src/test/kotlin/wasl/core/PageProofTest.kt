package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageProofTest {
    private val pageNonce = "A".repeat(22)
    private val appNonce = "B".repeat(22)
    private val proof = PageProof("abcdefghijklmnopqrstuv", "127.0.0.1:4000", appNonce)

    @Test
    fun answers_the_page_with_its_own_nonce_and_proof() {
        assertEquals("$appNonce.npaqdToFeSAG0iRqkR-bIOXxkZ8X3Py0lwyfHq-yImU", proof.answer(pageNonce))
    }

    @Test
    fun takes_the_proof_the_page_makes() {
        proof.answer(pageNonce)

        assertTrue(proof.accepts("6SX3pOHtTtut1wN_DpvT8QJvQ-r0hx-3MmmXXsxvqE8"))
    }

    @Test
    fun refuses_its_own_proof_sent_back() {
        val own = proof.answer(pageNonce).orEmpty().substringAfter('.')

        assertFalse(proof.accepts(own))
        assertFalse(proof.accepts(""))
    }

    @Test
    fun refuses_a_proof_before_the_nonce() {
        assertFalse(proof.accepts("6SX3pOHtTtut1wN_DpvT8QJvQ-r0hx-3MmmXXsxvqE8"))
    }

    @Test
    fun answers_nothing_but_a_nonce() {
        assertNull(proof.answer("A".repeat(21)))
        assertNull(proof.answer("A".repeat(21) + "|"))
    }

    @Test
    fun the_proof_belongs_to_the_port() {
        val other = PageProof("abcdefghijklmnopqrstuv", "127.0.0.1:4001", appNonce)

        assertNotEquals(proof.answer(pageNonce), other.answer(pageNonce))
    }
}
