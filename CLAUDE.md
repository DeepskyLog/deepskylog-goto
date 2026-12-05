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
- `mount/`: `MountDriver` (connect, position, goTo, stop; `target` and `epoch` when the mount tells) with one driver per `MountProtocol`: `Lx200Driver`, `NexStarDriver` and `IoptronDriver` over a `MountTransport` (`TcpTransport`, wrapped in `LoggingTransport`), `AlpacaDriver` over an `AlpacaClient` (`AlpacaHttpClient`: HTTP/1.0 on its own socket, as the release build allows no cleartext HTTP). Every socket is opened on the WiFi network (`WifiSocketConnector`). `MountLog` is the command log shown under Mount, kept by `MountCommands`, which converts the target to the mount's equinox and logs it.
- Android 17: connecting to the local network needs `ACCESS_LOCAL_NETWORK`, asked for in `MainActivity.withLocalNetwork()` before every mount command; without it the connection times out.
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
