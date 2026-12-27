package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.CustomProviderEngine
import com.example.domain.UrlParserAndCommandBuilder
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertTrue("Expected non-blank app_name", appName.isNotBlank())
    }

    @Test
    fun `parse route and export KeyCut providers json`() {
        val engine = CustomProviderEngine(OkHttpClient())
        val template = UrlParserAndCommandBuilder.buildProviderTemplateJson()
        val parsed = engine.parseProvidersJson(template)
        assertTrue("Expected template JSON to parse cleanly: ${parsed.exceptionOrNull()}", parsed.isSuccess)
        val list = parsed.getOrThrow()
        assertEquals(1, list.size)
        assertEquals("myapi", list[0].name)
        assertEquals(10, list[0].priority)

        val matched = engine.matchingProviders("https://www.tiktok.com/@user/video/99", list)
        assertEquals(1, matched.size)
        val notMatched = engine.matchingProviders("https://example.org/file.bin", list)
        assertEquals(0, notMatched.size)

        val nested = JSONObject("""{"data":{"items":[{"video_url":"https://cdn.test/v.mp4"}]}}""")
        assertEquals("https://cdn.test/v.mp4", engine.dig(nested, "data.items.0.video_url"))

        val exported = engine.exportProvidersJson(list)
        assertTrue(exported.contains("\"myapi\""))
        assertTrue(exported.contains("\"data.video_url\""))
    }

    @Test
    fun `auto rotation prioritizes healthy providers over cooling down ones`() {
        val engine = CustomProviderEngine(OkHttpClient())
        val now = 1_000_000L
        val coolingPrimary = com.example.data.local.CustomProviderEntity(
            id = 1,
            name = "primary_cooling",
            priority = 10,
            matchPatternsJson = """["youtu\\.be"]""",
            requestUrl = "https://a.example.com",
            consecutiveFailures = 3,
            cooldownUntil = now + 60_000L
        )
        val healthyBackup = com.example.data.local.CustomProviderEntity(
            id = 2,
            name = "backup_healthy",
            priority = 20,
            matchPatternsJson = """["youtu\\.be"]""",
            requestUrl = "https://b.example.com",
            consecutiveFailures = 0,
            cooldownUntil = 0L
        )

        val ordered = engine.orderProvidersForRotation(
            url = "https://youtu.be/abc12345678",
            providers = listOf(coolingPrimary, healthyBackup),
            nowMs = now
        )
        assertEquals("backup_healthy", ordered[0].name)
        assertEquals("primary_cooling", ordered[1].name)

        val intentRecipe = UrlParserAndCommandBuilder.buildAndroidIntentRecipe("kc_secret")
        assertTrue(intentRecipe.contains("clipfetch://download"))
        assertTrue(intentRecipe.contains("&key=kc_secret"))
    }

    @Test
    fun `embedded localhost api serves health discovery auth and files endpoints`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context as ClipFetchApp
        val server = app.container.localApiServer
        val prefs = app.container.preferencesRepository
        val client = OkHttpClient()

        kotlinx.coroutines.runBlocking {
            prefs.saveExternalApiKey("kc_test_key")
            val port = server.start(port = 0, allowLan = false).getOrThrow()
            try {
                // 1. Public discovery endpoint
                val rootReq = okhttp3.Request.Builder()
                    .url("http://127.0.0.1:$port/")
                    .get()
                    .build()
                client.newCall(rootReq).execute().use { res ->
                    assertEquals(200, res.code)
                    val body = res.body?.string().orEmpty()
                    val json = JSONObject(body)
                    assertEquals("ClipFetch Localhost API", json.getString("service"))
                    val endpointsArr = json.getJSONArray("endpoints")
                    val endpoints = (0 until endpointsArr.length()).map { endpointsArr.getString(it) }
                    assertTrue("Expected /api/v1/youtube in $endpoints", endpoints.any { it.contains("/api/v1/youtube") })
                    assertTrue("Expected unescaped slash in $body", body.contains("/api/v1/youtube"))
                }

                // 2. Public health endpoint
                val healthReq = okhttp3.Request.Builder()
                    .url("http://127.0.0.1:$port/api/v1/health")
                    .get()
                    .build()
                client.newCall(healthReq).execute().use { res ->
                    assertEquals(200, res.code)
                    val json = JSONObject(res.body?.string().orEmpty())
                    assertTrue(json.getBoolean("ok"))
                    assertTrue(json.getBoolean("running"))
                    assertTrue(json.getBoolean("auth_required"))
                }

                // 3. Protected endpoint rejects missing key
                val unauthReq = okhttp3.Request.Builder()
                    .url("http://127.0.0.1:$port/api/v1/jobs")
                    .get()
                    .build()
                client.newCall(unauthReq).execute().use { res ->
                    assertEquals(401, res.code)
                }

                // 4. Protected endpoints succeed with Bearer token
                val jobsReq = okhttp3.Request.Builder()
                    .url("http://127.0.0.1:$port/api/v1/jobs")
                    .header("Authorization", "Bearer kc_test_key")
                    .get()
                    .build()
                client.newCall(jobsReq).execute().use { res ->
                    assertEquals(200, res.code)
                    val json = JSONObject(res.body?.string().orEmpty())
                    assertTrue(json.getBoolean("ok"))
                }

                val filesReq = okhttp3.Request.Builder()
                    .url("http://127.0.0.1:$port/api/v1/files")
                    .header("X-API-Key", "kc_test_key")
                    .get()
                    .build()
                client.newCall(filesReq).execute().use { res ->
                    assertEquals(200, res.code)
                    val json = JSONObject(res.body?.string().orEmpty())
                    assertTrue(json.getBoolean("ok"))
                    assertTrue(json.has("files"))
                }

                // 5. Remote status & control endpoints
                val statusReq = okhttp3.Request.Builder()
                    .url("http://127.0.0.1:$port/api/v1/status")
                    .header("Authorization", "Bearer kc_test_key")
                    .get()
                    .build()
                client.newCall(statusReq).execute().use { res ->
                    assertEquals(200, res.code)
                    val json = JSONObject(res.body?.string().orEmpty())
                    assertTrue(json.getBoolean("ok"))
                    assertTrue(json.has("auto_download_after_select"))
                    assertTrue(json.has("save_folder"))
                }

                val jsonMedia = "application/json; charset=utf-8".toMediaType()
                val controlBody = """{"action":"set_auto_download","enabled":false}""".toRequestBody(jsonMedia)
                val controlReq = okhttp3.Request.Builder()
                    .url("http://127.0.0.1:$port/api/v1/control")
                    .header("Authorization", "Bearer kc_test_key")
                    .post(controlBody)
                    .build()
                client.newCall(controlReq).execute().use { res ->
                    assertEquals(200, res.code)
                    val json = JSONObject(res.body?.string().orEmpty())
                    assertTrue(json.getBoolean("ok"))
                    assertEquals(false, json.getBoolean("auto_download_after_select"))
                }

                // Restore auto-download default back to true via control endpoint
                val restoreBody = """{"action":"set_auto_download","enabled":true}""".toRequestBody(jsonMedia)
                client.newCall(
                    okhttp3.Request.Builder()
                        .url("http://127.0.0.1:$port/api/v1/control")
                        .header("Authorization", "Bearer kc_test_key")
                        .post(restoreBody)
                        .build()
                ).execute().use { res ->
                    assertEquals(200, res.code)
                }

                // 6. Remote YouTube trigger saves in app queue when no upstream extractor is configured
                val ytBody = """{"url":"https://youtu.be/dQw4w9WgXcQ","format":"mp3"}""".toRequestBody(jsonMedia)
                val ytReq = okhttp3.Request.Builder()
                    .url("http://127.0.0.1:$port/api/v1/youtube")
                    .header("Authorization", "Bearer kc_test_key")
                    .post(ytBody)
                    .build()
                var createdJobId = -1L
                client.newCall(ytReq).execute().use { res ->
                    assertEquals(202, res.code)
                    val json = JSONObject(res.body?.string().orEmpty())
                    assertTrue(json.getBoolean("ok"))
                    assertTrue(json.getBoolean("saved_in_app"))
                    createdJobId = json.getLong("job_id")
                    assertTrue(createdJobId > 0L)
                }

                // Clean up created test job via DELETE
                client.newCall(
                    okhttp3.Request.Builder()
                        .url("http://127.0.0.1:$port/api/v1/jobs/$createdJobId")
                        .header("Authorization", "Bearer kc_test_key")
                        .delete()
                        .build()
                ).execute().use { res ->
                    assertEquals(200, res.code)
                }

                assertTrue(UrlParserAndCommandBuilder.buildCurlRecipe("", "kc_test_key").contains("127.0.0.1:8765/api/v1/youtube"))
                assertTrue(UrlParserAndCommandBuilder.buildRemoteControlRecipe("", "kc_test_key").contains("/api/v1/control"))
            } finally {
                server.stop()
                prefs.saveExternalApiKey("")
            }
        }
    }

    @Test
    fun `default provider catalog seeds all 6 services and skips keyless providers in rotation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context as ClipFetchApp
        val repo = app.container.downloadRepository
        val engine = CustomProviderEngine(OkHttpClient())

        val defaults = com.example.data.remote.DefaultProvidersCatalog.defaultProviders()
        val expectedNames = setOf("SaverAPI", "FastSaver", "SaveAPI", "TrueScrape", "HuntAPI", "Apify")
        assertEquals(expectedNames, defaults.map { it.name }.toSet())
        assertEquals(1000, defaults.first { it.name == "FastSaver" }.monthlyQuotaCredits)
        assertEquals(1000, defaults.first { it.name == "SaveAPI" }.monthlyQuotaCredits)
        assertEquals(1000, defaults.first { it.name == "TrueScrape" }.monthlyQuotaCredits)

        // All defaults require keys and start blank, so rotation must skip them until configured
        val rotatedBeforeKey = engine.orderProvidersForRotation("https://youtu.be/dQw4w9WgXcQ", defaults)
        assertTrue("Expected keyless auth-required providers to be skipped", rotatedBeforeKey.isEmpty())

        // Once a user enters a key on FastSaver, rotation picks it up
        val withKey = defaults.map { if (it.name == "FastSaver") it.copy(apiKey = "test_key_123") else it }
        val rotatedAfterKey = engine.orderProvidersForRotation("https://youtu.be/dQw4w9WgXcQ", withKey)
        assertEquals(1, rotatedAfterKey.size)
        assertEquals("FastSaver", rotatedAfterKey[0].name)

        kotlinx.coroutines.runBlocking {
            val checkBlank = engine.checkProviderHealth(defaults.first { it.name == "SaverAPI" })
            assertEquals(false, checkBlank.ok)
            assertEquals("Key needed", checkBlank.statusLabel)

            // Idempotent seeding preserves user edits/API keys
            repo.ensureDefaultProvidersSeeded()
            val fastSaver = repo.getLocalProvidersSnapshot().first { it.name == "FastSaver" }
            repo.updateProviderApiKey(fastSaver.id, "my_saved_key")
            repo.ensureDefaultProvidersSeeded()
            val fastSaverReloaded = repo.getLocalProvidersSnapshot().first { it.name == "FastSaver" }
            assertEquals("my_saved_key", fastSaverReloaded.apiKey)
            // Clean up
            repo.updateProviderApiKey(fastSaver.id, "")
        }
    }

    @Test
    fun `main activity launches without crashing`() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java)
        controller.setup()
        val activity = controller.get()
        assertTrue("Expected MainActivity to be created", !activity.isFinishing)
        controller.pause().stop().destroy()
    }
}
