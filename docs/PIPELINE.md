# Pipeline readiness and local transport

Knot needs to know when Pipeline can accept a SOCKS5 connection.
It can leave login, routing and tunnel setup entirely to Pipeline.
The two Unix socket designs below are independent proposals for upstream.

## Current behavior with Pipeline v3.1.0

Knot picks a free loopback port, releases it and starts Pipeline.
Pipeline binds that port only after setting up the tunnel.
In the meantime, Knot can establish the TUN and show **Running**.
A shortcut opened then can reach the right port before anything is listening.

While the VPN is running, Knot uses two loopback SOCKS5 listeners.

```text
TUN → hev → SocksSplitProxy ── CONNECT ──→ Pipeline
                  │                           ↑
                  └── UDP ASSOCIATE           │
                      handled in Knot     WebView / Schedule
```

Knot excludes its own traffic from the TUN to avoid a routing loop.
WebView and Schedule connect directly to Pipeline's listener.

## Proposed startup

Keep the session in **Starting** until the listener is ready.
Then start the split proxy, establish the TUN, start hev and publish **Running**.
Readiness says nothing about the availability of any particular campus site.

During startup and shutdown, temporarily disable the academic and electricity shortcuts and timetable sync.
Otherwise a tap can select a direct connection for the whole visit.
Keep direct access when the VPN is off.

The [pinned release](../native/versions.env) has no readiness signal.
Knot could probe the loopback port during startup, closing the connection without sending data.
Stop retrying on success, cancellation, child exit or timeout.
A successful connection cannot identify which process claimed the port.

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
