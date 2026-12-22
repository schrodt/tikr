package app.tikr.overview

import android.content.Context
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Zuletzt geladene Projektliste, damit die Auswahl auch ohne Netz funktioniert. */
class OverviewStore(context: Context) {
    private val file = File(context.filesDir, "overview.json")
    private val state = MutableStateFlow(read())
    val list = state.asStateFlow()

    fun put(list: OverviewList) {
        file.writeText(PayloadJson.encodeToString(OverviewList.serializer(), list))
        state.value = list
    }

    fun clear() {
        file.delete()
        state.value = null
    }

    private fun read(): OverviewList? =
        runCatching { PayloadJson.decodeFromString(OverviewList.serializer(), file.readText()) }.getOrNull()

    companion object {
        fun config(c: ConnectorEntity): OverviewConfig =
            runCatching { PayloadJson.decodeFromString(OverviewConfig.serializer(), c.configJson) }.getOrDefault(OverviewConfig())

        /** Die eingeschaltete Projektübersicht. Es gibt nur eine; bei mehreren zählt die zuerst eingerichtete. */
        fun active(connectors: List<ConnectorEntity>): ConnectorEntity? =
            connectors.filter { it.enabled && it.type == ConnectorType.PROJECT_OVERVIEW.name }
                .minWithOrNull(compareBy({ it.createdAt }, { it.id }))
    }
}
