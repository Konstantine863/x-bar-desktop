package xbar.desktop.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class PlatformDetectionTest {

    @Test
    fun osFamilyByOsName() {
        assertEquals(OsFamily.WINDOWS, Platforms.osFamily("Windows 11"))
        assertEquals(OsFamily.WINDOWS, Platforms.osFamily("Windows 10"))
        assertEquals(OsFamily.LINUX, Platforms.osFamily("Linux"))
        assertEquals(OsFamily.UNSUPPORTED, Platforms.osFamily("Mac OS X"))
    }

    @Test
    fun overrideAndReset() {
        val fake = FakePlatform()
        try {
            Platforms.overrideForTests(fake)
            assertSame(fake, Platforms.current)
        } finally {
            Platforms.resetForTests()
        }
        assertEquals(
            Platforms.osFamily(System.getProperty("os.name").orEmpty()),
            Platforms.current.os,
            "после сброса определяется настоящая ОС",
        )
    }

    @Test
    fun identityDerivedFromCoreExecutable() {
        val fake = FakePlatform()
        assertEquals(OsFamily.LINUX, fake.identity.os)
        assertEquals(fake.arch, fake.identity.arch)
        assertEquals(fake.osLabel, fake.identity.osLabel)
        assertEquals(fake.appRoot, fake.identity.appRoot)
        assertEquals(fake.dataDir, fake.identity.dataDir)
        assertEquals(fake.coreExecutable.parent, fake.identity.coreDir)
        assertEquals(fake.coreExecutable, fake.identity.coreExecutable)
        assertEquals(fake.installKind, fake.identity.installKind)
    }
}
