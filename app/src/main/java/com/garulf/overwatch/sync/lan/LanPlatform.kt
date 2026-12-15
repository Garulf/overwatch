package com.garulf.overwatch.sync.lan

import android.content.Context
import android.net.ConnectivityManager
import com.garulf.overwatch.backup.share.NsdShareAdvertiser
import com.garulf.overwatch.backup.share.NsdTvFinder
import com.garulf.overwatch.backup.share.ShareAdvertiser
import com.garulf.overwatch.backup.share.TvFinder
import com.garulf.overwatch.backup.share.lanIpv4
import com.garulf.overwatch.sync.ProtectedFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.InetAddress

private const val SYNC_SERVICE_TYPE = "_ow-sync._tcp"
private const val PAIR_SERVICE_TYPE = "_ow-pair._tcp"

internal data class LanBinding(val handle: Long, val address: InetAddress)

internal interface LanPlatform {
    val finder: TvFinder
    val advertiser: ShareAdvertiser
    val pairingFinder: TvFinder
    val pairingAdvertiser: ShareAdvertiser
    fun binding(): LanBinding?
    fun identity(): LanIdentity
    fun load(id: String): List<LanPeer>
    fun save(id: String, peers: List<LanPeer>)
}

@Serializable
private data class PeerBook(val local: String, val peers: List<LanPeer>)

internal class AndroidLan(private val context: Context) : LanPlatform {
    override val finder by lazy { NsdTvFinder(context, SYNC_SERVICE_TYPE) }
    override val advertiser by lazy { NsdShareAdvertiser(context, SYNC_SERVICE_TYPE) }
    override val pairingFinder by lazy { NsdTvFinder(context, PAIR_SERVICE_TYPE) }
    override val pairingAdvertiser by lazy { NsdShareAdvertiser(context, PAIR_SERVICE_TYPE) }
    private val files by lazy { ProtectedFile(context, "peer-trust") }
    private val connectivity by lazy { context.getSystemService(ConnectivityManager::class.java) }

    override fun binding(): LanBinding? {
        val network = connectivity?.activeNetwork ?: return null
        val host = connectivity?.getLinkProperties(network)?.lanIpv4() ?: return null
        return LanBinding(network.networkHandle, InetAddress.getByName(host))
    }

    override fun identity() = loadIdentity { id -> load(id).isNotEmpty() }

    override fun load(id: String): List<LanPeer> {
        val text = files.read() ?: return emptyList()
        val stored = Json.decodeFromString<PeerBook>(text)
        return stored.peers.takeIf { stored.local == id }.orEmpty()
    }

    override fun save(id: String, peers: List<LanPeer>) {
        files.write(Json.encodeToString(PeerBook(id, peers)))
    }
}
