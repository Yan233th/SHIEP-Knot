# Campus sign-in

Knot can open the academic portal (EAMS) in WebView or read the same
student's [courses and exams](STUDENT-SCHEDULE.md) during a sync. Both use
the university's identity service (IDS). The electricity shortcut also uses
IDS, but opens a different service.

IDS authenticates the user and returns a callback URL. The destination
service establishes its own session when a client follows that callback.
The two designs below differ in **which client follows it**.

## Hook: WebView follows the callback

The EAMS and electricity shortcuts open the service in WebView first.
If the account's browser session is still valid, the page loads without
a separate sign-in check.

When the service redirects to IDS, `CampusWebActivity` intercepts the
initial top-level navigation to the expected sign-in page. Kotlin handles
authentication and gives the validated callback URL to WebView. The browser
follows it and keeps the resulting cookies in the account's profile.

Knot attempts automatic sign-in at most once per opening. If IDS requires
user interaction, WebView shows the official sign-in page. Once the service
page loads, the user can sign out without Knot signing them straight back in.

This design works well for web shortcuts: the service decides when to ask
for authentication. The cost is tracking which navigation belongs to the
initial sign-in, especially when the user cancels or leaves the page.

## Session First: the native client follows the callback

Schedule already does this for each sync. A temporary `EamsSession` follows
the callback, confirms that EAMS accepted the login, then fetches courses
and exams. Knot saves the events and discards the session.

Applying this design to shortcuts would change the order of operations:

1. The native client checks whether the account's WebView profile already
   has a usable service session, preserving any valid cookies.
2. If necessary, the client completes sign-in using that profile. If IDS
   needs the user, the browser takes over instead.
3. Once the session is ready, WebView opens the normal service URL. It
   never follows a callback that the native client has already used.

Schedule and WebView could then use the same EAMS client implementation
with separate cookie stores. The existing `EamsSession.login()` clears its
in-memory cookies, so it cannot be used unchanged with a browser profile.
The electricity site would need its own session checks.

This removes the initial IDS navigation hook. In return, Knot must know
how each service signals a successful login. Checking the home page in
Kotlin and then opening it in WebView can also fetch it twice.

## What to share

The two paths already share IDS address checks and form parsing. Either
design can put the remaining IDS rules in one stateless component. Keep
cookies with the caller: refreshing a timetable should neither sign the
browser in nor sign it out.

The EAMS home page needs a separate compatibility fix. EAMS can mistake
WebView's `X-Requested-With` header for a request for a page fragment.
`AcademicHome.kt` fetches the full document for that top-level GET.
Changing who signs in does not change how EAMS interprets the header.

## When to reconsider

Keep the hook for a shortcut when the browser already handles the service
well. Consider Session First when a native feature already knows how to
establish and verify the same service session.

Compare both paths with a fresh profile and an existing session. Count
requests before the page becomes usable, especially repeat visits to the
home page. Check that cancellation stops sign-in, switching accounts
isolates browser state, and signing out or losing a session mid-visit
does not trigger another automatic login.
