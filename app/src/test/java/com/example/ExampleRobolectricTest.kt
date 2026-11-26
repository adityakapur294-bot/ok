package com.example

import android.content.Context
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MergeHistoryDatabase
import com.example.data.local.MergeHistoryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: MergeHistoryDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MergeHistoryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `app name package name and zero ad permissions verified`() {
        assertEquals("Video Merger", context.getString(R.string.app_name))
        assertEquals("com.videomerger", context.packageName)

        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val permissions = pkgInfo.requestedPermissions?.toList().orEmpty()
        assertFalse(permissions.any { it.contains("AD_ID", ignoreCase = true) })
        assertFalse(permissions.any { it.contains("READ_EXTERNAL_STORAGE", ignoreCase = true) })
        assertFalse(permissions.any { it.contains("READ_MEDIA_VIDEO", ignoreCase = true) })
    }

    @Test
    fun `room merge history stores and deletes entries accurately`() = runTest {
        val dao = db.mergeHistoryDao()
        val id = dao.insert(
            MergeHistoryEntity(
                outputFilename = "My_Vacation.mp4",
                outputUriString = "content://media/external/video/media/1001",
                outputFolderDisplay = "Movies/VideoMerger",
                durationMs = 45_000L,
                width = 1920,
                height = 1080,
                fileSizeBytes = 24_500_000L,
                formatLabel = "MP4 • H.264",
                mergeTierName = "Direct Stream Copy",
                clipCount = 2,
                sourceNamesSummary = "My_Vacation.mp4 + Wedding_Clip.mp4",
                thumbnailPath = null
            )
        )

        val list = dao.observeAll().first()
        assertEquals(1, list.size)
        assertEquals("My_Vacation.mp4", list.first().outputFilename)
        assertEquals("Movies/VideoMerger", list.first().outputFolderDisplay)

        dao.deleteById(id)
        assertTrue(dao.observeAll().first().isEmpty())
    }
}
