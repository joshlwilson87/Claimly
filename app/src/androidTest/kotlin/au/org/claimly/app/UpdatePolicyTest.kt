package au.org.claimly.app

import org.junit.Assert.*
import org.junit.Test

class UpdatePolicyTest {
    private val current = UpdatePolicy.Identity("au.org.claimly.prototype", 4, setOf("a".repeat(64)))

    @Test fun acceptsNewerMatchingBuild() {
        assertNull(UpdatePolicy.rejection(current, current.copy(version = 5)))
    }

    @Test fun rejectsWrongPackageAndNonIncreasingVersion() {
        assertNotNull(UpdatePolicy.rejection(current, current.copy(packageName = "other", version = 5)))
        assertNotNull(UpdatePolicy.rejection(current, current))
        assertNotNull(UpdatePolicy.rejection(current, current.copy(version = 3)))
    }

    @Test fun rejectsMissingDifferentOrAdditionalSigners() {
        for (signers in listOf(emptySet<String>(), setOf("b".repeat(64)),
                current.signers + "b".repeat(64))) {
            assertNotNull(UpdatePolicy.rejection(current, current.copy(version = 5, signers = signers)))
        }
        val malformed = current.copy(signers = setOf("invalid"))
        assertNotNull(UpdatePolicy.rejection(malformed, malformed.copy(version = 5)))
    }
}
