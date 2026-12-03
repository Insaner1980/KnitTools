package com.finnvek.knittools.repository

import org.junit.Test

class BackupRestoreProcessTest {
    @Test fun interruptedRestoreReopensAndRecoversWithoutPartialDataOrMissingFiles() {
        org.junit.Assume.assumeNotNull(BackupRestoreProcessProbe.phase())
        val fixture = BackupRepositoryTest()
        try {
            fixture.setUp()
            fixture.verifyRecoveredProcessFixture()
        } finally {
            fixture.tearDown()
        }
    }
}
