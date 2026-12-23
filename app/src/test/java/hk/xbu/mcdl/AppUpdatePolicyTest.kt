package hk.xbu.mcdl

import org.junit.Assert.*
import org.junit.Test

class AppUpdatePolicyTest {
    @Test fun onlyNewerDownloadableVersionsPrompt() {
        assertTrue(shouldPromptAppUpdate(19, 20, null, true))
        assertFalse(shouldPromptAppUpdate(19, 19, null, true))
        assertFalse(shouldPromptAppUpdate(19, 18, null, true))
        assertFalse(shouldPromptAppUpdate(19, 20, null, false))
        assertFalse(shouldPromptAppUpdate(19, -1, null, true))
    }

    @Test fun ignoredVersionDoesNotHideLaterRelease() {
        assertFalse(shouldPromptAppUpdate(19, 20, 20, true))
        assertTrue(shouldPromptAppUpdate(19, 21, 20, true))
    }
}
