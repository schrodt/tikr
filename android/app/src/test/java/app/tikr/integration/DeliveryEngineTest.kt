package app.tikr.integration

import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.DeliveryEntity
import app.tikr.data.db.DeliveryStats
import app.tikr.data.db.DeliveryStatus
import app.tikr.data.db.IntegrationDao
import app.tikr.data.db.OutboxEventEntity
import app.tikr.data.db.PendingDelivery
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private class FakeDao : IntegrationDao {
    val connectors = mutableMapOf<String, ConnectorEntity>()
    val events = mutableMapOf<String, OutboxEventEntity>()
    val deliveries = mutableListOf<DeliveryEntity>()

    override fun observeConnectors(): Flow<List<ConnectorEntity>> = emptyFlow()
    override suspend fun getEnabledConnectors() = connectors.values.filter { it.enabled }
    override suspend fun getConnector(id: String) = connectors[id]
    override suspend fun upsertConnector(connector: ConnectorEntity) { connectors[connector.id] = connector }
    override suspend fun deleteConnector(connector: ConnectorEntity) { connectors.remove(connector.id) }
    override suspend fun getLink(connectorId: String, entryId: String): app.tikr.data.db.RemoteLinkEntity? = null
    override suspend fun upsertLink(link: app.tikr.data.db.RemoteLinkEntity) = Unit
    override suspend fun deleteLink(connectorId: String, entryId: String) = Unit
    override suspend fun deleteLinks(connectorId: String) = Unit
    override suspend fun openEntryIds(connectorId: String) = emptyList<String>()
    override suspend fun dropOpenDeliveries(connectorId: String, entryIds: List<String>) = Unit
    override suspend fun linkedEntryIds(connectorId: String) = emptyList<String>()
    override suspend fun getLinks(connectorId: String) = emptyList<app.tikr.data.db.RemoteLinkEntity>()
    override suspend fun upsertLinks(links: List<app.tikr.data.db.RemoteLinkEntity>) = Unit
    override suspend fun connectorsOfType(type: String) = emptyList<app.tikr.data.db.ConnectorEntity>()
    override suspend fun insertEvent(event: OutboxEventEntity) { events[event.eventId] = event }
    override suspend fun insertDeliveries(deliveries: List<DeliveryEntity>) { this.deliveries += deliveries }
    override suspend fun getPending() = deliveries.filter { it.status == DeliveryStatus.PENDING }
        .map { d -> events.getValue(d.eventId).let { PendingDelivery(d, it.payloadJson, it.type, it.createdAt) } }
        .sortedWith(compareBy({ it.delivery.connectorId }, { it.createdAt }))
    override suspend fun updateDelivery(eventId: String, connectorId: String, status: String, attempts: Int,
                                        nextAttemptAt: Long, error: String?, now: Long) {
        val i = deliveries.indexOfFirst { it.eventId == eventId && it.connectorId == connectorId }
        deliveries[i] = deliveries[i].copy(status = status, attempts = attempts, nextAttemptAt = nextAttemptAt,
            lastError = error, updatedAt = now)
    }
    override suspend fun retryFailed(now: Long) {}
    override suspend fun retryPending(connectorId: String, now: Long) = Unit
    override fun observeStats(): Flow<List<DeliveryStats>> = emptyFlow()
    override suspend fun pruneDelivered(before: Long) {}

    fun add(eventId: String, connectorId: String, createdAt: Long) {
        val json = PayloadJson.encodeToString(EventDto.serializer(), Fixtures.event().copy(eventId = eventId))
        events[eventId] = OutboxEventEntity(eventId, "entry.created", "e1", json, createdAt)
        deliveries += DeliveryEntity(eventId, connectorId, nextAttemptAt = 0, updatedAt = 0)
    }
}

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class DeliveryEngineTest {
    private fun connector(id: String, enabled: Boolean = true) =
        ConnectorEntity(id, id, ConnectorType.WEBHOOK.name, enabled, "{}", "", 0)

    @Test
    fun deliversInOrderAndBlocksConnectorAfterTransientError() = runBlocking {
        val dao = FakeDao()
        dao.connectors["a"] = connector("a")
        dao.connectors["b"] = connector("b")
        dao.add("1", "a", 1); dao.add("2", "a", 2); dao.add("3", "b", 3)
        val sent = mutableListOf<String>()
        val engine = DeliveryEngine(dao, { c ->
            object : Connector {
                override suspend fun deliver(event: EventDto): DeliveryResult {
                    sent += "${c.id}:${event.eventId}"
                    return if (c.id == "a") DeliveryResult.Retry("offline") else DeliveryResult.Success
                }
            }
        }, clock = { 1_000 })

        val next = engine.runOnce()
        assertEquals(listOf("a:1", "b:3"), sent) // Ereignis 2 wartet hinter 1
        assertEquals(1_000 + DeliveryEngine.backoffMs(1), next)
        assertEquals(DeliveryStatus.DONE, dao.deliveries.single { it.eventId == "3" }.status)
        assertEquals(1, dao.deliveries.single { it.eventId == "1" }.attempts)
    }

    @Test
    fun fatalErrorDoesNotBlockLaterEventsAndDisabledConnectorWaits() = runBlocking {
        val dao = FakeDao()
        dao.connectors["a"] = connector("a")
        dao.connectors["off"] = connector("off", enabled = false)
        dao.add("1", "a", 1); dao.add("2", "a", 2); dao.add("3", "off", 3)
        val engine = DeliveryEngine(dao, { _ ->
            object : Connector {
                override suspend fun deliver(event: EventDto) =
                    if (event.eventId == "1") DeliveryResult.Fatal("400") else DeliveryResult.Success
            }
        })
        assertNull(engine.runOnce())
        assertEquals(DeliveryStatus.FAILED, dao.deliveries.single { it.eventId == "1" }.status)
        assertEquals(DeliveryStatus.DONE, dao.deliveries.single { it.eventId == "2" }.status)
        assertEquals(DeliveryStatus.PENDING, dao.deliveries.single { it.eventId == "3" }.status)
    }

    @Test
    fun backoffGrowsAndIsCapped() {
        assertEquals(30_000L, DeliveryEngine.backoffMs(1))
        assertEquals(60_000L, DeliveryEngine.backoffMs(2))
        assertEquals(6 * 3_600_000L, DeliveryEngine.backoffMs(20))
    }

    @Test
    fun waitsWithoutLimitWhileTheReceiverIsAwayButGivesUpOnServerErrors() = runBlocking {
        suspend fun after(result: DeliveryResult, rounds: Int, dao: FakeDao = FakeDao()): DeliveryEntity {
            if (dao.deliveries.isEmpty()) { dao.connectors["a"] = connector("a"); dao.add("1", "a", 1) }
            var now = dao.deliveries.single().nextAttemptAt
            val engine = DeliveryEngine(dao, { object : Connector { override suspend fun deliver(event: EventDto) = result } }, clock = { now })
            repeat(rounds) { engine.runOnce(); now = dao.deliveries.single().nextAttemptAt }
            return dao.deliveries.single()
        }
        for (code in listOf(0, 429, 503)) assertEquals("$code", DeliveryStatus.PENDING, after(DeliveryResult.retry(code, "x"), 200).status)
        assertEquals(DeliveryStatus.PENDING, after(DeliveryResult.retry(500, "x"), DeliveryEngine.MAX_ATTEMPTS - 1).status)
        assertEquals(DeliveryStatus.FAILED, after(DeliveryResult.retry(500, "x"), DeliveryEngine.MAX_ATTEMPTS).status)
        // Langes Warten zählt nicht: Ein einzelner Serverfehler danach beendet nichts.
        val dao = FakeDao()
        after(DeliveryResult.retry(0, "x"), 100, dao)
        assertEquals(DeliveryStatus.PENDING, after(DeliveryResult.retry(500, "x"), 1, dao).status)
    }
}
