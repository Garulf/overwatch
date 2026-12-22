package com.garulf.overwatch.steam

import android.app.Application
import org.robolectric.annotation.Config
import coil3.intercept.Interceptor
import coil3.request.ImageRequest
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.size.Size
import com.garulf.overwatch.apps.ArtSize
import com.garulf.overwatch.ui.art.DecodeSizeInterceptor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SteamArtTest {
    private val fixed = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps"
    private val hashedCapsule = "${STEAM_CDN_BASE}steam/apps/3768760/abc123/library_capsule.jpg?t=1700000000"
    private val assets = SteamAssets(3768760, hashedCapsule, null, null, null)

    @Test
    fun fixedPathWhenNoAssets() {
        assertEquals(
            listOf("$fixed/440/library_600x900.jpg"),
            steamArtCandidates(SteamArt(440, SteamArtKind.CAPSULE), null),
        )
    }

    @Test
    fun hashedPathFirst() {
        assertEquals(
            listOf(hashedCapsule, "$fixed/3768760/library_600x900.jpg"),
            steamArtCandidates(SteamArt(3768760, SteamArtKind.CAPSULE), assets),
        )
    }

    @Test
    fun missingHashedUrlLeavesFixedPath() {
        assertEquals(
            listOf("$fixed/3768760/header.jpg"),
            steamArtCandidates(SteamArt(3768760, SteamArtKind.HEADER), assets),
        )
    }

    @Test
    fun tileHeroDoesNotFallBackToHeaderSoTheTileCanChooseItsOwnChain() {
        assertEquals(
            listOf("$fixed/620/library_hero.jpg"),
            steamArtCandidates(SteamArt(620, SteamArtKind.TILE_HERO), null),
        )
    }

    @Test
    fun wideCapsuleIsAFixedPath() {
        val hashed = assets.copy(hero = "${STEAM_CDN_BASE}steam/apps/3768760/h/library_hero.jpg")
        assertEquals(
            listOf("$fixed/3768760/capsule_616x353.jpg"),
            steamArtCandidates(SteamArt(3768760, SteamArtKind.CAPSULE_WIDE), hashed),
        )
        assertEquals(
            listOf("${STEAM_CDN_BASE}steam/apps/3768760/h/library_hero.jpg", "$fixed/3768760/library_hero.jpg"),
            steamArtCandidates(SteamArt(3768760, SteamArtKind.TILE_HERO), hashed),
        )
    }

    @Test
    fun heroFallsBackToHeader() {
        assertEquals(
            listOf("$fixed/620/library_hero.jpg", "$fixed/620/header.jpg"),
            steamArtCandidates(SteamArt(620, SteamArtKind.HERO), null),
        )
    }

    @Test
    fun backdropPrefersTheDoubleSizeHeroThenTheHero() {
        assertEquals(
            listOf("$fixed/620/library_hero_2x.jpg", "$fixed/620/library_hero.jpg"),
            steamArtCandidates(SteamArt(620, SteamArtKind.BACKDROP), null),
        )
        val hashed = assets.copy(hero = "${STEAM_CDN_BASE}steam/apps/3768760/h/library_hero.jpg?t=17")
        assertEquals(
            listOf(
                "${STEAM_CDN_BASE}steam/apps/3768760/h/library_hero_2x.jpg?t=17",
                "$fixed/3768760/library_hero_2x.jpg",
                "${STEAM_CDN_BASE}steam/apps/3768760/h/library_hero.jpg?t=17",
                "$fixed/3768760/library_hero.jpg",
            ),
            steamArtCandidates(SteamArt(3768760, SteamArtKind.BACKDROP), hashed),
        )
    }

    @Test
    fun logoFixedPath() {
        assertEquals(
            listOf("$fixed/620/logo.png"),
            steamArtCandidates(SteamArt(620, SteamArtKind.LOGO), null),
        )
    }

    @Test
    fun customCdnBaseIsUsed() {
        assertEquals(
            listOf("http://cdn.test/steam/apps/440/header.jpg"),
            steamArtCandidates(SteamArt(440, SteamArtKind.HEADER), null, "http://cdn.test/"),
        )
    }

    @Test
    fun keyerNamesAppAndKind() {
        val keyer = SteamArtKeyer()
        val options = coil3.request.Options(RuntimeEnvironment.getApplication())
        assertEquals("steam-art:440:CAPSULE", keyer.key(SteamArt(440, SteamArtKind.CAPSULE), options))
    }

    @Test
    fun decodeSizesPinned() {
        assertEquals(ArtSize(240, 360), SteamArtKind.CAPSULE.decode)
        assertEquals(ArtSize(774, 362), SteamArtKind.HEADER.decode)
        assertEquals(ArtSize(1280, 413), SteamArtKind.HERO.decode)
        assertEquals(ArtSize(600, 240), SteamArtKind.LOGO.decode)
        assertEquals(ArtSize(920, 430), SteamArtKind.TILE_HERO.decode)
        assertEquals(ArtSize(616, 353), SteamArtKind.CAPSULE_WIDE.decode)
        assertEquals(ArtSize(2560, 827), SteamArtKind.BACKDROP.decode)
    }

    @Test
    fun interceptorSetsSizeFromKind() {
        SteamArtKind.entries.filter { it.decode != null }.forEach { kind ->
            val chain = RecordingChain(SteamArt(440, kind))
            runBlocking { DecodeSizeInterceptor().intercept(chain) }
            assertEquals(Size(kind.decode!!.width, kind.decode.height), chain.sizeAtProceed)
        }
    }

    @Test
    fun interceptorLeavesOtherModelsAlone() {
        listOf("https://example.test/a.png").forEach { data ->
            val chain = RecordingChain(data)
            runBlocking { DecodeSizeInterceptor().intercept(chain) }
            assertSame(chain.originalSize, chain.sizeAtProceed)
        }
    }

    private class RecordingChain(
        data: Any,
        override val size: Size = Size(100, 50),
        private val seen: MutableList<Size> = mutableListOf(),
    ) : Interceptor.Chain {
        override val request: ImageRequest =
            ImageRequest.Builder(RuntimeEnvironment.getApplication()).data(data).build()
        val originalSize = size
        val sizeAtProceed: Size get() = seen.single()

        override fun withRequest(request: ImageRequest): Interceptor.Chain = this

        override fun withSize(size: Size): Interceptor.Chain = RecordingChain(request.data, size, seen)

        override suspend fun proceed(): ImageResult {
            seen += size
            return ErrorResult(null, request, IllegalStateException("recorded"))
        }
    }
}
