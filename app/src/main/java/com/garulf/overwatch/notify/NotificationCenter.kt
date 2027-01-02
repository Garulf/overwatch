package com.garulf.overwatch.notify

import com.garulf.overwatch.data.OwnEventDao
import com.garulf.overwatch.data.OwnEventEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val ARRIVAL_BUFFER = 64

class NotificationCenter(
    private val dao: OwnEventDao,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
) : NoticePoster, SystemNoticeSink {
    private val lock = Any()
    private val ownWrites = Mutex()

    private var own: List<Notice> = emptyList()
    private var system: Map<String, Notice> = emptyMap()
    private var enabled: Set<NoticeFamily> = NoticeFamily.entries.toSet()

    private val _notices = MutableStateFlow<List<Notice>>(emptyList())
    private val _unseenCount = MutableStateFlow(0)
    private val _arrivals = MutableSharedFlow<Notice>(
        extraBufferCapacity = ARRIVAL_BUFFER,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val notices: StateFlow<List<Notice>> = _notices
    val unseenCount: StateFlow<Int> = _unseenCount
    val arrivals: SharedFlow<Notice> = _arrivals

    init {
        scope.launch { ownWrites.withLock { reloadOwn() } }
    }

    override fun post(event: OwnEvent) {
        scope.launch {
            val loaded = ownWrites.withLock {
                dao.upsert(event.toEntity(postedAt = clock()))
                reloadOwn()
            }
            if (event.toast) loaded.firstOrNull { it.key == event.key }?.let(::announce)
        }
    }

    /** A notice to toast for [event] without storing it again, or null while its family is off. */
    fun toastOf(event: OwnEvent): Notice? =
        event.toEntity(postedAt = clock()).toNotice()?.takeIf { it.family in synchronized(lock) { enabled } }

    fun setEnabledFamilies(families: Set<NoticeFamily>) = synchronized(lock) {
        enabled = families
        publish()
    }

    suspend fun followFamilies(families: Flow<Set<NoticeFamily>>) {
        families.collect { setEnabledFamilies(it) }
    }

    override fun replaceSystem(list: List<Notice>) = synchronized(lock) {
        system = list.associateBy { it.key }.mapValues { (key, notice) ->
            notice.copy(firstSeenAt = system[key]?.firstSeenAt)
        }
        publish()
    }

    override fun onSystemPosted(notice: Notice) {
        val fresh = notice.copy(firstSeenAt = null)
        synchronized(lock) {
            system = system + (fresh.key to fresh)
            publish()
        }
        announce(fresh)
    }

    override fun onSystemRemoved(key: String) = synchronized(lock) {
        system = system - key
        publish()
    }

    suspend fun markAllSeen() {
        val now = clock()
        synchronized(lock) {
            system = system.mapValues { (_, notice) -> notice.firstSeenAt?.let { notice } ?: notice.copy(firstSeenAt = now) }
            publish()
        }
        ownWrites.withLock {
            dao.markAllSeen(now)
            reloadOwn()
        }
    }

    fun isNew(notice: Notice, now: Long): Boolean = notice.isNewAt(now)

    private suspend fun reloadOwn(): List<Notice> {
        dao.deleteSeenAtOrBefore(clock() - OWN_EVENT_EXPIRY_MS)
        dao.keepNewest(OWN_EVENT_CAP)
        val loaded = dao.all().mapNotNull { it.toNotice() }
        synchronized(lock) {
            own = loaded
            publish()
        }
        return loaded
    }

    private fun announce(notice: Notice) {
        if (notice.family in synchronized(lock) { enabled }) _arrivals.tryEmit(notice)
    }

    private fun publish() {
        val visible = (own + system.values).filter { it.family in enabled }.sortedByDescending { it.postedAt }
        _notices.value = visible
        _unseenCount.value = visible.count { it.firstSeenAt == null }
    }
}

private fun OwnEvent.toEntity(postedAt: Long) = OwnEventEntity(
    key = key,
    family = family.name,
    title = title,
    body = body,
    packageName = (target as? NoticeTarget.OpenApp)?.packageName,
    target = target.encode(),
    postedAt = postedAt,
    firstSeenAt = null,
)

private fun OwnEventEntity.toNotice(): Notice? {
    val noticeFamily = NoticeFamily.entries.firstOrNull { it.name == family } ?: return null
    val noticeTarget = decodeTarget(target) ?: return null
    return Notice(key, noticeFamily, title, body, packageName, postedAt, firstSeenAt, noticeTarget)
}

private const val APP_PREFIX = "app:"
private const val GAMES = "games"
private const val BACKUP = "backup"
private const val SOFTWARE_UPDATES = "software_updates"

private fun NoticeTarget.encode(): String = when (this) {
    is NoticeTarget.OpenApp -> APP_PREFIX + packageName
    NoticeTarget.Doorbell -> "doorbell"
    NoticeTarget.Games -> GAMES
    NoticeTarget.Backup -> BACKUP
    NoticeTarget.SoftwareUpdates -> SOFTWARE_UPDATES
    is NoticeTarget.SystemIntent -> error("Only Overwatch's own events are stored")
}

private fun decodeTarget(encoded: String): NoticeTarget? = when {
    encoded.startsWith(APP_PREFIX) -> NoticeTarget.OpenApp(encoded.removePrefix(APP_PREFIX))
    encoded == "doorbell" -> NoticeTarget.Doorbell
    encoded == GAMES -> NoticeTarget.Games
    encoded == BACKUP -> NoticeTarget.Backup
    encoded == SOFTWARE_UPDATES -> NoticeTarget.SoftwareUpdates
    else -> null
}
