package com.garulf.overwatch.profile

import kotlin.random.Random

@JvmInline
value class ProfileId(val value: String)

val OWNER_PROFILE = ProfileId("owner")

val ProfileId.isOwner: Boolean get() = this == OWNER_PROFILE

fun newProfileId(random: Random, taken: Set<String>): ProfileId {
    while (true) {
        val candidate = "p" + random.nextInt().toUInt().toString(16).padStart(8, '0')
        if (candidate !in taken) return ProfileId(candidate)
    }
}
