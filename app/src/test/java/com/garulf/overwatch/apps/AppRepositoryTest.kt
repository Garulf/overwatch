package com.garulf.overwatch.apps

import android.content.Intent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val OWN = "com.garulf.overwatch"

@OptIn(ExperimentalCoroutinesApi::class)
class AppRepositoryTest {
    private class FakeSource(var items: List<LaunchableApp>) : AppSource {
        override fun query() = items
    }

    private class ScriptedSource(private val steps: List<() -> List<LaunchableApp>>) : AppSource {
        private val calls = AtomicInteger()
        override fun query() = steps[calls.getAndIncrement()]()
    }

    private fun app(pkg: String) = LaunchableApp(pkg, "$pkg.Main", pkg, true)

    @Test
    fun uninstalledAppsDropOut() = runTest {
        val source = FakeSource(listOf(app("a"), app("b")))
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = AppRepository(source, TestScope(dispatcher), dispatcher)

        repository.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), repository.apps.value.orEmpty().map { it.packageName })

        source.items = listOf(app("a"))
        repository.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a"), repository.apps.value.orEmpty().map { it.packageName })
    }

    @Test
    fun appsAreNullUntilFirstQuery() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = AppRepository(FakeSource(emptyList()), TestScope(dispatcher), dispatcher)
        assertNull(repository.apps.value)
        repository.refresh()
        advanceUntilIdle()
        assertEquals(emptyList<LaunchableApp>(), repository.apps.value)
    }

    @Test
    fun slowOlderQueryDoesNotOverwriteNewerOne() {
        val release = CountDownLatch(1)
        val source = ScriptedSource(
            listOf(
                { release.await(); listOf(app("old")) },
                { listOf(app("new")) },
            ),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val repository = AppRepository(source, scope, Dispatchers.IO)

        repository.refresh()
        Thread.sleep(200)
        repository.refresh()
        awaitTrue { repository.apps.value?.map { it.packageName } == listOf("new") }
        release.countDown()
        Thread.sleep(300)

        assertEquals(listOf("new"), repository.apps.value.orEmpty().map { it.packageName })
        scope.cancel()
    }

    @Test
    fun throwingSourceKeepsPreviousList() = runTest {
        val source = ScriptedSource(
            listOf(
                { listOf(app("a")) },
                { throw IllegalStateException("package manager died") },
            ),
        )
        val dispatcher = StandardTestDispatcher(testScheduler)
        val uncaught = mutableListOf<Throwable>()
        val scope = CoroutineScope(dispatcher + CoroutineExceptionHandler { _, e -> uncaught += e })
        val repository = AppRepository(source, scope, dispatcher)

        repository.refresh()
        advanceUntilIdle()
        repository.refresh()
        advanceUntilIdle()

        assertEquals(emptyList<Throwable>(), uncaught)
        assertEquals(listOf("a"), repository.apps.value.orEmpty().map { it.packageName })
    }

    private class FakeCache(var stored: List<LaunchableApp>?) : AppListCache {
        override fun read() = stored
        override fun write(apps: List<LaunchableApp>) {
            stored = apps
        }
    }

    @Test
    fun cachedListIsPublishedBeforeTheSourceIsQueried() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        lateinit var repository: AppRepository
        var seenAtQuery: List<String>? = null
        val source = object : AppSource {
            override fun query(): List<LaunchableApp> {
                seenAtQuery = repository.apps.value?.map { it.packageName }
                return listOf(app("fresh"))
            }
        }
        repository = AppRepository(source, TestScope(dispatcher), dispatcher, FakeCache(listOf(app("cached"))))

        repository.refresh()
        advanceUntilIdle()

        assertEquals(listOf("cached"), seenAtQuery)
    }

    @Test
    fun refreshReplacesCachedListAndStoresIt() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = FakeCache(listOf(app("cached")))
        val repository = AppRepository(FakeSource(listOf(app("fresh"))), TestScope(dispatcher), dispatcher, cache)

        repository.refresh()
        advanceUntilIdle()

        assertEquals(listOf("fresh"), repository.apps.value.orEmpty().map { it.packageName })
        assertEquals(listOf("fresh"), cache.stored.orEmpty().map { it.packageName })
    }

    @Test
    fun failingSourceKeepsCachedList() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val source = object : AppSource {
            override fun query(): List<LaunchableApp> = throw IllegalStateException("down")
        }
        val repository = AppRepository(source, TestScope(dispatcher), dispatcher, FakeCache(listOf(app("cached"))))

        repository.refresh()
        advanceUntilIdle()

        assertEquals(listOf("cached"), repository.apps.value.orEmpty().map { it.packageName })
        assertNull(repository.discoveryIssue.value)
    }

    @Test
    fun retryWhileBackingOffStartsImmediatelyAndCancelsRemainingAttempts() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val source = ScriptedSource(listOf({ error("not ready") }, { listOf(app("fresh")) }))
        val repository = AppRepository(source, this, dispatcher)
        repository.refresh()
        runCurrent()
        assertEquals(AppDiscoveryIssue.DELAYED, repository.discoveryIssue.value)
        repository.refresh()
        runCurrent()
        assertEquals(listOf(app("fresh")), repository.apps.value)
        assertNull(repository.discoveryIssue.value)
        advanceUntilIdle()
        assertEquals(listOf(app("fresh")), repository.apps.value)
    }

    @Test
    fun slowFirstScanOffersRecoveryWithoutWaitingForTheQueryToReturn() = runTest {
        val pending = ArrayDeque<Runnable>()
        val io = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) = pending.addLast(block)
        }
        val repository = AppRepository(FakeSource(listOf(app("fresh"))), this, io)
        repository.refresh()
        runCurrent()
        pending.removeFirst().run() // Let the cache read finish and hold the package query.
        advanceUntilIdle()
        assertEquals(AppDiscoveryIssue.DELAYED, repository.discoveryIssue.value)
        while (pending.isNotEmpty()) {
            pending.removeFirst().run()
            runCurrent()
        }
        assertEquals(listOf(app("fresh")), repository.apps.value)
        assertNull(repository.discoveryIssue.value)
    }

    @Test
    fun throwingSourceIsRetriedUntilItPublishes() = runTest {
        val source = ScriptedSource(
            listOf(
                { throw IllegalStateException("not ready") },
                { throw IllegalStateException("not ready") },
                { listOf(app("a")) },
            ),
        )
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = AppRepository(source, TestScope(dispatcher), dispatcher)

        repository.refresh()
        advanceUntilIdle()

        assertEquals(listOf("a"), repository.apps.value.orEmpty().map { it.packageName })
    }

    @Test
    fun retriesGiveUpAfterTheBackoffSchedule() = runTest {
        val calls = AtomicInteger()
        val source = object : AppSource {
            override fun query(): List<LaunchableApp> {
                calls.incrementAndGet()
                throw IllegalStateException("never")
            }
        }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = AppRepository(source, TestScope(dispatcher), dispatcher)

        repository.refresh()
        advanceUntilIdle()

        assertEquals(4, calls.get())
        assertNull(repository.apps.value)
        assertEquals(AppDiscoveryIssue.FAILED, repository.discoveryIssue.value)
    }

    private fun awaitTrue(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertTrue(condition())
    }

    private fun TestScope.collectPackageEvents(repository: AppRepository): List<PackageEvent> {
        val events = mutableListOf<PackageEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.packageEvents.collect { events += it } }
        return events
    }

    private fun TestScope.packageRepository(): AppRepository {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return AppRepository(FakeSource(emptyList()), TestScope(dispatcher), dispatcher)
    }

    @Test
    fun addedPackageEmitsInstalled() = runTest {
        val repository = packageRepository()
        val events = collectPackageEvents(repository)

        repository.onPackageChanged(Intent.ACTION_PACKAGE_ADDED, "com.example.game", replacing = false, ownPackage = OWN)

        assertEquals(listOf(PackageEvent("com.example.game", updated = false)), events)
    }

    @Test
    fun replacedPackageEmitsUpdated() = runTest {
        val repository = packageRepository()
        val events = collectPackageEvents(repository)

        repository.onPackageChanged(Intent.ACTION_PACKAGE_REPLACED, "com.example.game", replacing = true, ownPackage = OWN)

        assertEquals(listOf(PackageEvent("com.example.game", updated = true)), events)
    }

    @Test
    fun addedWithReplacingDoesNotPostInstalled() = runTest {
        val repository = packageRepository()
        val events = collectPackageEvents(repository)

        repository.onPackageChanged(Intent.ACTION_PACKAGE_ADDED, "com.example.game", replacing = true, ownPackage = OWN)
        repository.onPackageChanged(Intent.ACTION_PACKAGE_REMOVED, "com.example.game", replacing = false, ownPackage = OWN)
        repository.onPackageChanged(Intent.ACTION_PACKAGE_CHANGED, "com.example.game", replacing = false, ownPackage = OWN)

        assertEquals(emptyList<PackageEvent>(), events)
    }

    @Test
    fun ownPackageNeverPosts() = runTest {
        val repository = packageRepository()
        val events = collectPackageEvents(repository)

        repository.onPackageChanged(Intent.ACTION_PACKAGE_ADDED, OWN, replacing = false, ownPackage = OWN)
        repository.onPackageChanged(Intent.ACTION_PACKAGE_REPLACED, OWN, replacing = true, ownPackage = OWN)

        assertEquals(emptyList<PackageEvent>(), events)
    }

    @Test
    fun packageChangeRefreshesTheList() = runTest {
        val source = FakeSource(listOf(app("a")))
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = AppRepository(source, TestScope(dispatcher), dispatcher)

        repository.onPackageChanged(Intent.ACTION_PACKAGE_REMOVED, "b", replacing = false, ownPackage = OWN)
        advanceUntilIdle()

        assertEquals(listOf("a"), repository.apps.value.orEmpty().map { it.packageName })
    }
}
