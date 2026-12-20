# Campus sign-in

Knot can open the academic portal (EAMS) in WebView or import a student's [courses or exams](STUDENT-SCHEDULE.md) into Schedule.
Both use the university's identity service (IDS).
The electricity shortcut also uses IDS, but opens a different service.
The eHall shortcut opens in the system browser, which handles sign-in and onward navigation.

The campus card shortcut opens the [ePay portal](https://epay.shiep.edu.cn/plat/) through its official CAS sign-in link.
The portal itself is visible to guests, so opening its home page directly would not trigger sign-in.
The registered callback already contains a return URL for ePay's login transit page.
Knot checks that URL as part of the service and preserves it when passing the ticket back to WebView.
WebView uses its default HTTP cache policy, so it can reuse static assets.
The ePay page separately stores a batch of time-limited payment codes in the account’s `localStorage` and handles their rotation.
Knot does not read these codes.
Back closes the view, and the toolbar's Home action returns to the portal without starting sign-in again.

IDS authenticates the user and returns a callback URL.
Following that URL establishes a session with the destination service.
Both diagrams show a shortcut opening without an existing session.
Compare the **Follow callback** arrows to see which client completes sign-in.

## Hook: WebView follows the callback

The EAMS, electricity and ePay shortcuts use this flow today.
If the browser session is still valid, the first request goes straight to the page.

```text
WebView    Kotlin       IDS      Service
   |          |          |          |
   |------------------------------->|  Open service
   |<-------------------------------|  Redirect to IDS
   |--------->|          |          |  Sign-in hook
   |          |--------->|          |  Authenticate
   |          |<---------|          |  Callback URL
   |<---------|          |          |  Validated URL
   |------------------------------->|  Follow callback
   |<-------------------------------|  Session cookie
   |------------------------------->|  Request page
   |<-------------------------------|  Page
```

`CampusWebActivity` intercepts only the initial top-level navigation to the expected IDS sign-in page.
WebView keeps the resulting service cookies in the account's profile.

Knot attempts automatic sign-in at most once per opening.
If IDS requires user interaction, WebView shows the official sign-in page.
Once the service takes over, the user can sign out without Knot signing them straight back in.

Signing out of a service leaves WebView open. The toolbar’s Close button ends the visit.
If EAMS redirects to the bare IDS login page over HTTP, Knot opens that page over HTTPS without starting another sign-in.

This design works well for web shortcuts: the service decides when to ask for authentication.
The cost is tracking which navigation belongs to the initial sign-in, especially when the user cancels or leaves the page.

## Session First: the native client follows the callback

Schedule uses this flow for personal imports. A temporary `EamsSession` follows the callback and confirms that EAMS accepted the login.
One coroutine owns the session. Course and exam requests that overlap use it in turn, as do both queries in **Sync all**. Each request keeps its own target term and saves its own result.
The owner resolves each semester ID once per session. It never carries cookies across routes or retries a failed sign-in for the next request. It releases the session as soon as no requests remain.

If shortcuts adopted Session First, the native client would first check for a valid session using the account's WebView profile.

```text
WebView    Kotlin       IDS      Service
   |          |          |          |
   |          |-------------------->|  Check session
   |          |<--------------------|  Redirect to IDS
   |          |--------->|          |  Authenticate
   |          |<---------|          |  Callback URL
   |          |-------------------->|  Follow callback
   |          |<--------------------|  Session cookie
   |<---------|          |          |  Open home URL
   |------------------------------->|  Request page
   |<-------------------------------|  Page
```

The native client would verify the session and make its cookies available to WebView.
WebView would open the home URL without replaying the callback.
If IDS requires user interaction, the browser would take over at sign-in.

Schedule and WebView could then use the same EAMS client implementation with separate cookie stores.
The existing `EamsSession.login()` clears its in-memory cookies, so it cannot be used unchanged with a browser profile.
The electricity site would need its own session checks.

This removes the initial IDS navigation hook.
In return, Knot must know how each service signals a successful login.
Checking the home page in Kotlin and then opening it in WebView can also fetch it twice.

## What to share

WebView and Schedule both call `signInWithIds`.
It validates the service and form, checks for a CAPTCHA, and submits the form at most once.
It returns a validated callback URL for the caller to follow.

Each caller supplies its own HTTP requests and keeps its own cookies.
Refreshing a timetable leaves the browser session unchanged.

The EAMS home page needs a separate compatibility fix.
EAMS can mistake WebView's `X-Requested-With` header for a request for a page fragment.
`AcademicHome.kt` fetches the full document for that top-level GET.
Changing who signs in does not change how EAMS interprets the header.

## Clearing web data

Settings → Local data → Web data removes cookies, cache and site storage for every Knot account after confirmation.
Saved credentials and schedules are separate, so a later visit can sign in again automatically.
This does not sign out other browsers or apps.
**Local data → Remove account** targets only that account’s profile. Clearing credentials in Settings leaves existing sessions alone.

Knot deletes inactive account profiles directly.
If WebView keeps a profile loaded, Knot clears its browsing data in place and waits for the completion callback.
Before opening the next campus page, Knot retries deleting empty profiles and takes any profile it reuses off the cleanup list.

## When to reconsider

Keep the hook for a shortcut when the browser already handles the service well.
Consider Session First when a native feature already knows how to establish and verify the same service session.

Compare both paths with a fresh profile and an existing session.
Count requests before the page becomes usable, especially repeat visits to the home page.
Check that cancellation stops sign-in, switching accounts isolates browser state, and signing out or losing a session mid-visit does not trigger another automatic login.
