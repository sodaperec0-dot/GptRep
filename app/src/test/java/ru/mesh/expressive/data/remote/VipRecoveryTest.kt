package ru.mesh.expressive.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VipRecoveryTest {
    private val syntheticCode = "r".repeat(43)

    @Test
    fun restoresAnExistingInviteFromCodeOrCanonicalLink() {
        val invite = "https://diktan.ru/#$syntheticCode"
        assertEquals(syntheticCode, VipAccounts.recoveryCode(invite))
        assertEquals(invite, VipAccounts.inviteFromRecovery(" $syntheticCode "))
        assertEquals(invite, VipAccounts.inviteFromRecovery(invite))
    }

    @Test
    fun rejectsIdsAndLinksOutsideTheExactReMeshOrigin() {
        listOf(
            "967a0d7c91bf",
            "http://diktan.ru/#$syntheticCode",
            "https://diktan.ru:444/#$syntheticCode",
            "https://diktan.ru.example/#$syntheticCode",
            "https://diktan.ru/other#$syntheticCode",
            "https://person@diktan.ru/#$syntheticCode"
        ).forEach { input ->
            assertTrue(runCatching { VipAccounts.inviteFromRecovery(input) }.isFailure)
        }
    }
}
