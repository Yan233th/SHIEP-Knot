package io.github.yan233th.shiepknot.vpn

/**
 * Minimal hev-socks5-tunnel YAML. Keep this deliberately small and explicit.
 */
object HevConfig {
    fun render(socksPort: Int): String {
        require(socksPort in 1..65535) { "invalid socks port: $socksPort" }
        return """
            |misc:
            |  task-stack-size: 86016
            |  connect-timeout: 10000
            |  read-write-timeout: 60000
            |  log-level: warn
            |  limit-nofile: 65535
            |tunnel:
            |  mtu: 8500
            |  ipv4: 198.18.0.1
            |  ipv6: 'fc00::1'
            |socks5:
            |  port: $socksPort
            |  address: 127.0.0.1
            |  udp: 'udp'
            |
        """.trimMargin()
    }
}
