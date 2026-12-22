package app.tikr.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.integration.WebhookConfig
import app.tikr.overview.OverviewConfig
import app.tikr.tmetric.TMetricConfig
import app.tikr.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Zugangsdaten stehen nie in der Datenbank (und damit nicht im Android-Backup), sind beim Lesen aber da. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class ConnectorSecretsTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val file = ctx.getDatabasePath("secrets-test.db")
    private fun open() = Room.databaseBuilder(ctx, AppDatabase::class.java, file.name).allowMainThreadQueries().build()
    private val prefs = ctx.getSharedPreferences(ConnectorSecrets.PREFS, Context.MODE_PRIVATE)

    @After fun tearDown() { ctx.deleteDatabase(file.name); prefs.edit().clear().commit() }

    private val webhook = WebhookConfig(url = "https://example.org/hook", bearerToken = "GEHEIM-1", hmacSecret = "GEHEIM-2", headers = mapOf("X-Key" to "GEHEIM-3"))
    private val connectors = listOf(
        ConnectorEntity("w", "Webhook", ConnectorType.WEBHOOK.name, configJson = PayloadJson.encodeToString(WebhookConfig.serializer(), webhook), createdAt = 0),
        ConnectorEntity("t", "TMetric", ConnectorType.TMETRIC.name, createdAt = 0,
            configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), TMetricConfig("GEHEIM-4", 7, "Konto", projectMap = mapOf("p" to 5L)))),
        ConnectorEntity("o", "Übersicht", ConnectorType.PROJECT_OVERVIEW.name, createdAt = 0,
            configJson = PayloadJson.encodeToString(OverviewConfig.serializer(), OverviewConfig("https://example.org", "GEHEIM-5", "alex"))),
    )

    private suspend fun check(db: AppDatabase) {
        val dao = db.integrationDao()
        assertEquals(webhook, PayloadJson.decodeFromString(WebhookConfig.serializer(), dao.getConnector("w")!!.configJson))
        assertEquals("GEHEIM-4", PayloadJson.decodeFromString(TMetricConfig.serializer(), dao.connectorsOfType("TMETRIC").single().configJson).token)
        for (list in listOf(dao.getEnabledConnectors(), dao.observeConnectors().first())) {
            assertEquals("GEHEIM-5", PayloadJson.decodeFromString(OverviewConfig.serializer(), list.single { it.id == "o" }.configJson).token)
        }
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
    }

    private fun filesContainSecrets() = file.parentFile!!.listFiles { f -> f.name.startsWith(file.name) }!!
        .any { "GEHEIM" in it.readBytes().toString(Charsets.ISO_8859_1) }

    @Test
    fun secretsStayOutOfTheDatabase() = runBlocking {
        val db = open().withSecrets(ConnectorSecrets(ctx))
        connectors.forEach { db.integrationDao().upsertConnector(it) }
        check(db)
        assertFalse(filesContainSecrets())
        // Entfernte Zugangsdaten und gelöschte Verbindungen bleiben nicht liegen.
        db.integrationDao().upsertConnector(connectors[0].copy(configJson = PayloadJson.encodeToString(WebhookConfig.serializer(), WebhookConfig(url = "https://example.org"))))
        assertEquals("", PayloadJson.decodeFromString(WebhookConfig.serializer(), db.integrationDao().getConnector("w")!!.configJson).bearerToken)
        db.integrationDao().deleteConnector(connectors[1])
        assertFalse(prefs.contains("t"))
        // Nach einer Wiederherstellung ohne Zugangsdaten bleibt der Rest der Einrichtung erhalten.
        prefs.edit().clear().commit()
        val restored = PayloadJson.decodeFromString(OverviewConfig.serializer(), db.integrationDao().getConnector("o")!!.configJson)
        assertEquals(OverviewConfig("https://example.org", "", "alex"), restored)
        db.close()
    }

    @Test
    fun existingConnectionsAreMoved() = runBlocking {
        open().apply { connectors.forEach { integrationDao().upsertConnector(it) }; openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }; close() }
        assertTrue(filesContainSecrets())
        val db = open().withSecrets(ConnectorSecrets(ctx))
        check(db) // schon vor dem Umzug lesbar
        db.moveSecrets()
        db.moveSecrets()
        check(db)
        assertFalse(filesContainSecrets())
        db.close()
    }
}
