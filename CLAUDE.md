# CLAUDE.md

DeepskyLog GoTo: an Android app (Kotlin, Jetpack Compose, Gradle) that shows
DeepskyLog in a web view and slews a telescope mount to the object of
DeepskyLog's At the eyepiece page. See `README.md` for what it does.

## Commands

- Unit tests: `./gradlew testDebugUnitTest`
- Lint: `./gradlew lintDebug` (keep it at zero warnings; report in `app/build/reports/lint-results-debug.txt`)
- Install on the connected device: `./gradlew installDebug` (`adb` is in `~/Android/Sdk/platform-tools`)
- The debug build opens DeepskyLog on this computer at `http://localhost:8000`: run `adb reverse tcp:8000 tcp:80` (lost when the cable is unplugged).
- Launcher icon: `python3 make_icon.py ../DeepskyLog/deepskylog/public/images/icons/icon-512.png app/src/main/res preview.png`

## Layout

- `MainActivity.kt`: the web view, the `dslgoto://` links (`goto` from the page or the browser, `login` at the end of a Google/GitHub login), downloads, file uploads; implements `ui.AppState`.
- `ui/AppScreen.kt`: the top bar (Lists, Mount), the GoTo bar with Stop, the mount settings sheet.
- `mount/`: `MountDriver` (connect, position, goTo, stop) with one driver per `MountProtocol`; `Lx200Driver` speaks LX200 over an `Lx200Transport` (`Lx200TcpTransport`, its socket on the WiFi network: `WifiSocketConnector`).
- `astro/Precession.kt`: J2000 ⇄ equinox of the date (the mount's `epoch` setting).
- `AppLogin.kt`: the PKCE login handover with DeepskyLog's `AppLoginController`.

## The web side

It lives in the DeepskyLog repository (`~/GitHub/DeepskyLog/deepskylog`):
`AtTheEyepiece::gotoLink()` (the link: degrees, `epoch=J2000` for deep-sky
objects, `date` for the solar system), `AtTheEyepiece::lists()` and
`/observing-lists/eyepiece` (the start page), `AppLoginController`
(`/app/login`, `/app/login/redeem`). The page recognises the app by
`DeepskyLogGoTo/` in the user agent. A change of the link format needs both
projects.

Package `be.deepskylog.telescope`: `goto` is a Java keyword.
