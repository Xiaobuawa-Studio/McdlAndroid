package hk.xbu.mcdl

import org.junit.Assert.*
import org.junit.Test

class DownloadBatchPolicyTest {
    private fun task(status: Int, owned: Boolean = true) = DownloadStatus(-1, "文件", status, 0, 0, 0, null, owned = owned)

    @Test fun apkOpeningOverridesGenericAndIncorrectServerMime() {
        assertEquals(APK_OPEN_MIME, downloadOpenMime("game.APK", "application/octet-stream", null))
        assertEquals(APK_OPEN_MIME, downloadOpenMime("update.apk", "application/zip", "application/octet-stream"))
        assertEquals("application/zip", downloadOpenMime("addon.zip", "application/octet-stream", "application/zip"))
        assertEquals("application/octet-stream", downloadOpenMime("unknown", "", null))
    }

    @Test fun onlyCompletedOwnedDownloadsWithRecordedFilesAllowFileDeletion() {
        val finished = task(8).copy(uri = "content://media/external/downloads/19")
        assertTrue(finished.canDeleteDownloadedFile())
        assertFalse(finished.copy(owned = false).canDeleteDownloadedFile())
        assertFalse(finished.copy(status = 4).canDeleteDownloadedFile())
        assertFalse(finished.copy(uri = "").canDeleteDownloadedFile())
    }

    @Test fun mixedSelectionOnlyEnablesEligibleActions() {
        assertTrue(DownloadBatchAction.Pause.applies(task(2)))
        assertFalse(DownloadBatchAction.Pause.applies(task(2, owned = false)))
        assertTrue(DownloadBatchAction.Resume.applies(task(4)))
        assertFalse(DownloadBatchAction.Resume.applies(task(8)))
        assertTrue(DownloadBatchAction.Cancel.applies(task(1, owned = false)))
        assertFalse(DownloadBatchAction.Cancel.applies(task(8)))
        assertFalse(DownloadBatchAction.RemoveHistory.applies(task(2)))
        assertTrue(DownloadBatchAction.RemoveHistory.applies(task(4)))
        assertFalse(DownloadBatchAction.RemoveHistory.applies(task(4, owned = false)))
        assertTrue(DownloadBatchAction.RemoveHistory.applies(task(8)))
        assertTrue(DownloadBatchAction.RemoveHistory.applies(task(16, owned = false)))
        assertTrue(DownloadBatchAction.Cancel.confirm)
        assertTrue(DownloadBatchAction.RemoveHistory.confirm)
    }
}
