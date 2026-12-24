package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PageProofTest {
    private val pageNonce = "A".repeat(22)
    private val appNonce = "B".repeat(22)
    private val proof = proofAt("127.0.0.1:4000")

    private fun proofAt(address: String) = PageProof("abcdefghijklmnopqrstuv", address, pageNonce, appNonce)

    @Test
    fun signs_for_the_app_and_for_the_next_token() {
        assertEquals("npaqdToFeSAG0iRqkR-bIOXxkZ8X3Py0lwyfHq-yImU", proof.ofApp())
        assertEquals("QMtVSYw5Z3kNt8eya2XM2QasampuzNHTB4MPGmfvohY", proof.nextToken())
    }

    @Test
    fun takes_only_the_proof_the_page_makes() {
        assertTrue(proof.accepts("6SX3pOHtTtut1wN_DpvT8QJvQ-r0hx-3MmmXXsxvqE8"))
        assertFalse(proof.accepts(proof.ofApp()))
        assertFalse(proof.accepts(proof.nextToken()))
        assertFalse(proof.accepts(""))
    }

    @Test
    fun the_proof_belongs_to_the_port() {
        assertNotEquals(proof.ofApp(), proofAt("127.0.0.1:4001").ofApp())
    }

    @Test
    fun knows_a_nonce() {
        assertTrue(PageProof.isNonce(pageNonce))
        assertFalse(PageProof.isNonce("A".repeat(21)))
        assertFalse(PageProof.isNonce("A".repeat(21) + "|"))
    }
}
