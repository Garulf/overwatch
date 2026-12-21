package com.garulf.overwatch.web

import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.RestoreRequest
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.web.registry.EntryContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class LinkedTv(val name: String, val address: PhoneAccessAddress?)

class WebContext(
    val tvName: () -> String,
    val activeProfile: Flow<ProfileId>,
    val profiles: Flow<List<Profile>>,
    val contextFor: (person: ProfileId, client: String) -> EntryContext,
    val exportBackup: suspend (includeSecrets: Boolean) -> String,
    val backupFileName: () -> String,
    val previewBackup: suspend (client: String, text: String) -> DecodeResult,
    val importBackup: suspend (client: String, request: RestoreRequest) -> ImportResult,
    val locks: Flow<SettingsLocks> = flowOf(SettingsLocks()),
    val linkedTvs: Flow<List<LinkedTv>> = flowOf(emptyList()),
    val remote: suspend (kotlinx.serialization.json.JsonObject) -> kotlinx.serialization.json.JsonObject? = { null },
)
