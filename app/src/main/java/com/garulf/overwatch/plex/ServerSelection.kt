package com.garulf.overwatch.plex

fun ownedServers(resources: List<PlexResource>): List<PlexResource> =
    resources.filter { it.owned && "server" in it.provides.split(',') }

fun connectionCandidates(resource: PlexResource): List<String> {
    val usable = resource.connections.filterNot { ':' in it.address }
    val local = usable.filter { it.local && !it.relay }
    val remote = usable.filter { !it.local && !it.relay }
    val relay = usable.filter { it.relay }
    return (secureThenPlain(local) + secure(remote) + relay.map { it.uri })
        .filter { it.isNotEmpty() }
        .distinct()
}

private fun secure(connections: List<PlexConnection>): List<String> =
    connections.map { it.uri }.filter { it.startsWith("https://") }

private fun secureThenPlain(connections: List<PlexConnection>): List<String> =
    secure(connections) +
        connections.filter { isPrivateAddress(it.address) }.map { "http://${it.address}:${it.port}" }

fun isPrivateAddress(address: String): Boolean {
    val octets = address.split('.').map { it.toIntOrNull() ?: return false }
    if (octets.size != 4 || octets.any { it !in 0..255 }) return false
    val (a, b) = octets
    return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
}

fun PlexResource.toServerConfig(preferredUri: String?): PlexServerConfig =
    PlexServerConfig(clientIdentifier, name, connectionCandidates(this), preferredUri)

fun serverAccessToken(resources: List<PlexResource>, machineId: String): String? =
    resources.firstOrNull { it.clientIdentifier == machineId && "server" in it.provides.split(',') }?.accessToken
