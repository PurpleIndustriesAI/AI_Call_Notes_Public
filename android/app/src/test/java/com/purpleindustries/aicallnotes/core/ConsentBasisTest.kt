package com.purpleindustries.aicallnotes.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsentBasisTest {
    @Test fun inPersonIsTheDefaultAndNeedsOnlyTheUser() {
        assertEquals(ConsentBasis.IN_PERSON, ConsentBasis.DEFAULT)
        assertEquals(1, ConsentBasis.DEFAULT.confirmations.size)
    }

    @Test fun aPhoneCallNeedsEverybody() =
        assertTrue(ConsentBasis.PHONE_CALL.confirmations.contains("Everybody on the call agreed"))

    @Test fun onlyAKnownBasisIsAccepted() {
        ConsentBasis.entries.forEach { assertEquals(it, ConsentBasis.of(it.stored)) }
        assertNull(ConsentBasis.of(null))
        assertNull(ConsentBasis.of("granted"))
    }
}
