# Pipeline readiness and local transport

Knot needs to know when Pipeline can accept a SOCKS5 connection.
It can leave login, routing and tunnel setup entirely to Pipeline.
The two Unix socket designs below are independent proposals for upstream.

## Current behavior with Pipeline v3.1.0

Home observes process-local tunnel state without starting or binding the VPN service.
An accepted Start request enters **Starting** before Android delivers the service intent.
If launching the service fails, Knot restores the previous state.

Knot picks a free loopback port, releases it and starts Pipeline.
Pipeline binds that port only after setting up the tunnel.
The [pinned release](../native/versions.env) has no readiness signal.
During **Starting**, Knot tries to connect to the loopback port and closes the connection without sending data.
It retries after 25 ms, doubling the delay up to 250 ms, with a 60-second deadline.
The probe checks that the port accepts connections but cannot identify its owner.

Once the listener accepts a connection, Knot starts the split proxy, establishes the Android TUN, starts hev and publishes **Running**.
This indicates local readiness only.
Individual campus sites may still be unavailable.

While the VPN is running, Knot uses two loopback SOCKS5 listeners.

```text
TUN → hev → SocksSplitProxy ── CONNECT ──→ Pipeline
                  │                           ↑
                  └── UDP ASSOCIATE           │
                      handled in Knot     WebView / Schedule
```

Knot excludes its own traffic from the TUN to avoid a routing loop.
WebView and Schedule connect directly to Pipeline's listener.

Knot disables embedded web shortcuts and personal course and exam imports during startup and shutdown.
These actions can use a direct connection when the VPN is off.
Public calendar and classroom downloads never depend on Pipeline.

Knot watches the child with `process.waitFor()` from startup through shutdown.
Stop, permission revocation and child exit cancel pending startup and release the session's resources.
A timeout or unexpected exit ends the session in **Failed**.
Log output is independent of the tunnel state and proxy.
The process keeps a bounded in-memory buffer after the service stops.
Only the visible Logs tab subscribes to snapshots and parses ANSI colors.

## Proposed readiness notification over a Unix datagram socket

Before launch, Knot would bind a fresh `ready.sock` in a private session directory and pass its path in Pipeline's environment.
With `--bind 127.0.0.1:0`, the OS would assign the port directly to Pipeline.

```text
Knot                                  Pipeline
bind ready.sock
launch ─────────────────────────────→ set up tunnel
                                      bind SOCKS5 listener
receive on ready.sock ←────────────── send bound address once
close and unlink ready.sock
activate VPN
```

One datagram carries the actual loopback address and port.
Knot validates the endpoint before activating the VPN.
This replaces both the port reservation and the probe loop.
Logs stay on `stderr` and `stdout` stays free.

Stop, timeout or child exit must interrupt the wait and release the session's resources.
Ignore late notifications from previous sessions.
Keep log delivery independent of session state.
Use `process.waitFor()` to observe exit throughout the session.

## Optional SOCKS5 transport over a Unix stream

Pipeline could bind a private `pipeline.sock` at a path supplied by Knot.
Each CONNECT would use its own bidirectional stream.
With the address known in advance, the datagram need only signal readiness.
The socket path can exist before the listener is ready.
Remove it on session teardown, including after an unexpected child exit.

```text
TUN → hev ─────────┐
                   ├→ SocksSplitProxy ── CONNECT over pipeline.sock ─→ Pipeline
WebView / Schedule ┘  (loopback TCP)
                      └── UDP stays in Knot
```

The SOCKS5 request still carries the target hostname or IP address and port.
Preserve half-close and backpressure in both directions.
Keep TCP as the default for standalone Pipeline users.

Knot's WebView and Java proxy APIs expect a host and port.
Routing them through the existing split proxy leaves one loopback listener, but adds a relay hop for these clients and shares the proxy's session limit.
Pipeline would also need to support both TCP and Unix streams.

The notification alone solves the startup problem.
Evaluate the stream separately if keeping Pipeline's listener private justifies those costs.
