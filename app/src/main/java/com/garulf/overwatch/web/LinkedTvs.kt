package com.garulf.overwatch.web

import com.garulf.overwatch.sync.PairingUi
import com.garulf.overwatch.sync.lan.LanState
import java.net.Inet4Address
import java.net.InetAddress

internal fun phoneAddress(peer: InetAddress?, payload: String): PhoneAccessAddress? {
    if (peer !is Inet4Address || !(peer.isSiteLocalAddress || peer.isLinkLocalAddress)) return null
    val port = payload.toIntOrNull()?.takeIf { it in phonePorts } ?: return null
    return PhoneAccessAddress(peer.hostAddress ?: return null, port)
}

internal fun linkedTvs(pairing: PairingUi, lan: LanState, enabled: Boolean): List<LinkedTv> =
    lan.peers.mapNotNull { peer ->
        val link = pairing.links[peer.id] ?: return@mapNotNull null
        if (link.pairing != peer.pairingId || link.initial) return@mapNotNull null
        val available = enabled && peer.id in lan.connected && peer.id in pairing.live
        LinkedTv(peer.name, pairing.phoneAddresses[peer.id].takeIf { available })
    }
