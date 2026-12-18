package com.garulf.overwatch.web.registry

import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

enum class Gate { NONE, AREA, OWNER }

enum class Scope { DEVICE, PERSON }

sealed interface Kind {
    val type: String

    data object Toggle : Kind {
        override val type = "toggle"
    }

    data class Option(val value: String, val label: String)

    data class Choice(val options: List<Option>) : Kind {
        override val type = "choice"
    }

    data class Slider(val min: Int, val max: Int, val step: Int, val autoId: String?) : Kind {
        override val type = "slider"
    }

    data class Text(val placeholder: String) : Kind {
        override val type = "text"
    }

    data object Secret : Kind {
        override val type = "secret"
    }

    data class ListOf(val itemActions: List<String>) : Kind {
        override val type = "list"
    }

    data object Flow : Kind {
        override val type = "flow"
    }

    data object OnTv : Kind {
        override val type = "ontv"
    }

    data object Info : Kind {
        override val type = "info"
    }
}

sealed interface WriteResult {
    data object Ok : WriteResult
    data class Invalid(val message: String) : WriteResult
    data object Stale : WriteResult
}

sealed interface ActionResult {
    data class Ok(val result: JsonElement = JsonNull) : ActionResult
    data class Invalid(val message: String) : ActionResult
    data object Stale : ActionResult
}

class EntryContext(
    val person: ProfileId,
    val actions: SettingsActions,
    val settings: Flow<LauncherSettings>,
    val status: StatusControls?,
    val client: String,
    val activeProfile: Flow<ProfileId>,
)

class SettingEntry(
    val id: String,
    val category: SettingsCategory,
    val label: String,
    val subtitle: String? = null,
    val gate: Gate,
    val scope: Scope,
    val kind: Kind,
    val covers: Set<String>,
    val read: (EntryContext) -> Flow<JsonElement>,
    val write: (suspend (EntryContext, JsonElement) -> WriteResult)? = null,
    val actions: Map<String, suspend (EntryContext, JsonObject) -> ActionResult> = emptyMap(),
)
