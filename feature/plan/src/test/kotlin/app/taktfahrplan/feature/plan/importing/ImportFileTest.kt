package app.taktfahrplan.feature.plan.importing

import android.content.Context
import android.content.pm.ProviderInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.IOException
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
class ImportFileTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val uri = Uri.parse("content://org.example.files/favourites.json")

    private fun serve(bytes: ByteArray, at: Uri = uri) =
        shadowOf(context.contentResolver).registerInputStreamSupplier(at) { bytes.inputStream() }

    private fun fail(with: () -> InputStream) = shadowOf(context.contentResolver).registerInputStreamSupplier(uri, with)

    private suspend fun read(from: Uri = uri) = context.readImportFile(from)

    @Test
    fun readImportFile_utf8_isItsText() = runTest {
        serve("Zürich «40C3»".toByteArray())

        assertEquals(ImportFile.Text("Zürich «40C3»"), read())
    }

    @Test
    fun readImportFile_byteOrderMark_isNotPartOfTheText() = runTest {
        serve("\uFEFF{}".toByteArray())

        assertEquals(ImportFile.Text("{}"), read())
    }

    @Test
    fun readImportFile_empty_isEmptyText() = runTest {
        serve(ByteArray(0))

        assertEquals(ImportFile.Text(""), read())
    }

    @Test
    fun readImportFile_atTheLimit_isRead() = runTest {
        serve(ByteArray(MAX_IMPORT_BYTES) { 'a'.code.toByte() })

        assertEquals(MAX_IMPORT_BYTES, (read() as ImportFile.Text).text.length)
    }

    /** The provider says nothing about its size, and the stream has no end. */
    @Test
    fun readImportFile_endless_isTooLargeWithoutReadingOn() = runTest {
        var readBytes = 0
        fail {
            object : InputStream() {
                override fun read(): Int = 'a'.code.also { readBytes++ }
            }
        }

        assertEquals(ImportFile.TooLarge, read())
        assertEquals(MAX_IMPORT_BYTES + 1, readBytes)
    }

    @Test
    fun readImportFile_notText_isUnreadable() = runTest {
        serve(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 0xFF.toByte(), 0xFE.toByte()))

        assertEquals(ImportFile.Unreadable, read())
    }

    @Test
    fun readImportFile_providerThrows_isUnreadable() = runTest {
        listOf(SecurityException(), IllegalStateException(), NullPointerException()).forEach { error ->
            fail { throw error }
            assertEquals(error.toString(), ImportFile.Unreadable, read())
        }
        fail {
            object : InputStream() {
                override fun read(): Int = throw IOException()
            }
        }
        assertEquals(ImportFile.Unreadable, read())
    }

    @Test
    fun readImportFile_notAContentAddress_isNotRead() = runTest {
        val file = Uri.parse("file:///data/data/app.taktfahrplan/databases/plan.db")
        serve("secret".toByteArray(), at = file)

        assertEquals(ImportFile.Unreadable, read(file))
    }

    @Test
    fun readImportFile_ourOwnProvider_isNotRead() = runTest {
        shadowOf(context.packageManager).addOrUpdateProvider(
            ProviderInfo().apply {
                packageName = context.packageName
                name = "OwnProvider"
                authority = "own.share"
            },
        )
        listOf("content://own.share/plan", "content://0@own.share/plan").map(Uri::parse).forEach { own ->
            serve("secret".toByteArray(), at = own)

            assertEquals("$own", ImportFile.Unreadable, read(own))
        }
    }
}
