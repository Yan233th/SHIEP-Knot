package io.github.yan233th.shiepknot.vpn

/**
 * hev-socks5-tunnel YAML.
 *
 * [mapdns] is required for campus domain routing: system DNS hits [DNS_ADDRESS],
 * hev returns fake IPs in [MAPPED_NETWORK]/[MAPPED_NETMASK], and SOCKS CONNECT
 * is restored to the original hostname for Pipeline whitelist matching.
 * Without mapdns, TUN only ever carries real IPs and domain rules never fire.
 */
object HevConfig {
    const val TUN_ADDRESS = "198.18.0.1"
    const val TUN_IPV6_ADDRESS = "fc00::1"
    const val DNS_ADDRESS = "198.18.0.2"
    const val MAPPED_NETWORK = "100.64.0.0"
    const val MAPPED_NETMASK = "255.192.0.0"
    const val MTU = 1500

    fun render(socksPort: Int): String {
        require(socksPort in 1..65535) { "invalid socks port: $socksPort" }
        return """
            |tunnel:
            |  mtu: $MTU
            |  ipv4: $TUN_ADDRESS
            |  ipv6: '$TUN_IPV6_ADDRESS'
            |  multi-queue: false
            |  icmp: 'off'
            |
            |socks5:
            |  address: 127.0.0.1
            |  port: $socksPort
            |  udp: 'udp'
            |
            |mapdns:
            |  address: $DNS_ADDRESS
            |  port: 53
            |  network: $MAPPED_NETWORK
            |  netmask: $MAPPED_NETMASK
            |  cache-size: 10000
            |
            |misc:
            |  log-file: stderr
            |  log-level: warn
            |  task-stack-size: 86016
            |  tcp-buffer-size: 65536
            |  max-session-count: 1024
            |  connect-timeout: 10000
            |  read-write-timeout: 60000
            |  limit-nofile: 65535
            |
        """.trimMargin()
    }
}
