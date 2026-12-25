package dev.jdtech.jellyfin.core.presentation.household

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZipDocumentHandlerTest {
    @Test fun rejectsAbsentAndKnownTvStub() {
        assertFalse(zipDocumentHandlerAvailable(null,null))
        assertFalse(zipDocumentHandlerAvailable("com.android.documentsui",null))
        assertFalse(zipDocumentHandlerAvailable("com.android.tv.frameworkpackagestubs","com.android.tv.frameworkpackagestubs.Stubs\$DocumentsStub"))
        assertFalse(zipDocumentHandlerAvailable("com.android.tv.frameworkpackagestubs",".Stubs\$DocumentsStub"))
    }
    @Test fun doesNotBlockOtherLegitimateHandlers() {
        assertTrue(zipDocumentHandlerAvailable("com.google.android.documentsui","com.android.documentsui.files.FilesActivity"))
        assertTrue(zipDocumentHandlerAvailable("example.vendor.picker","example.vendor.picker.OpenDocumentActivity"))
    }
}
