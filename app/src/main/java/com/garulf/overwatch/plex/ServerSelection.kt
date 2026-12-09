package com.garulf.overwatch.plex

fun ownedServers(resources: List<PlexResource>): List<PlexResource> =
    resources.filter { it.owned && "server" in it.provides.split(',') }

fun connectionCandidates(resource: PlexResource): List<String> {
    val usable = resource.connections.filterNot { ':' in it.address }
    val local = usable.filter { it.local && !it.relay }
    val remote = usable.filter { !it.local && !it.relay }
    val relay = usable.filter { it.relay }
    return (secureThenPlain(local) + secureThenPlain(remote) + relay.map { it.uri })
        .filter { it.isNotEmpty() }
        .distinct()
}

private fun secureThenPlain(connections: List<PlexConnection>): List<String> =
    connections.map { it.uri }.filter { it.startsWith("https://") } +
        connections.map { "http://${it.address}:${it.port}" }

fun PlexResource.toServerConfig(preferredUri: String?): PlexServerConfig =
    PlexServerConfig(clientIdentifier, name, connectionCandidates(this), preferredUri)
