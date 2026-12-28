package com.purpleindustries.aicallnotes.core

/**
 * Whose consent a recording rests on, stored with the recording. Nevada asks for one person in an in person
 * conversation and for everybody on a phone call.
 */
enum class ConsentBasis(val stored: String, val label: String, val confirmations: List<String>) {
    IN_PERSON(
        "one_party_in_person",
        "In person",
        listOf("I am in this conversation and I agree to record it"),
    ),
    PHONE_CALL(
        "all_parties_phone_call",
        "Phone call on speaker",
        listOf("Everybody on the call knows about the recording", "Everybody on the call agreed", "This is not an emergency call"),
    );

    companion object {
        val DEFAULT = IN_PERSON

        /** Null for a missing or unknown value, so a recording never starts on a guess. */
        fun of(stored: String?): ConsentBasis? = entries.firstOrNull { it.stored == stored }
    }
}
