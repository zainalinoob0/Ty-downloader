package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ClipFetchDatabase
import com.example.data.remote.DefaultProvidersCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class ClipFetchUiRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `all four tabs render and navigate without crashing`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("url_input").assertIsDisplayed()

        // Toggle bulk batch mode on Fetch screen
        composeTestRule.onNodeWithTag("mode_bulk_chip").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bulk_url_input").assertExists()
        composeTestRule.onNodeWithTag("mode_single_chip").performClick()
        composeTestRule.waitForIdle()

        // Library tab
        composeTestRule.onNodeWithTag("nav_library").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("library_search_input").assertIsDisplayed()

        // Files tab
        composeTestRule.onNodeWithTag("nav_files").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("files_search_input").assertIsDisplayed()

        // Server tab — scroll down to Auto-Rotation API Pool and verify default cards render
        composeTestRule.onNodeWithTag("nav_server").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("local_api_restart_button").assertExists()
        composeTestRule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasTestTag("check_all_apis_button"))
        composeTestRule.onNodeWithTag("check_all_apis_button").assertIsDisplayed()

        // Back to Fetch
        composeTestRule.onNodeWithTag("nav_fetch").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("url_input").assertIsDisplayed()
    }

    @Test
    fun `database upgrades cleanly from older schema versions and downgrades without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(1, 2, 3, 4, 6).forEach { oldVersion ->
            val dbName = "clipfetch_migration_test_v$oldVersion.db"
            context.deleteDatabase(dbName)

            val config = SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(oldVersion) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS custom_providers (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, requestUrl TEXT NOT NULL)"
                        )
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldV: Int, newV: Int) = Unit
                    override fun onDowngrade(db: SupportSQLiteDatabase, oldV: Int, newV: Int) = Unit
                })
                .build()
            FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
                helper.writableDatabase.execSQL("INSERT INTO custom_providers (name, requestUrl) VALUES ('OldApi', 'https://old.example.com')")
            }

            val migrated = Room.databaseBuilder(context, ClipFetchDatabase::class.java, dbName)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .allowMainThreadQueries()
                .build()
            try {
                runBlocking {
                    migrated.customProviderDao().insertIgnoreAll(DefaultProvidersCatalog.defaultProviders())
                    assertEquals(6, migrated.customProviderDao().getAll().size)
                }
            } finally {
                migrated.close()
                context.deleteDatabase(dbName)
            }
        }
    }
}
