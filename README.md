# DeepskyLog GoTo (Android)

The companion app of [DeepskyLog](https://www.deepskylog.org) (source:
the DeepskyLog repository, `deepskylog/`), which holds the web side: the
At the eyepiece page with its GoTo link, the list of lists the app starts on,
and the app login.

DeepskyLog in an app that can steer the telescope. The app shows DeepskyLog in
a web view, starting on the lists to take to the telescope
(`/observing-lists/eyepiece`). Each list opens its *At the eyepiece* page
(`/observing-list/{slug}/eyepiece`), whose **GoTo** button slews the mount
at once. A slew shows the object, the mount's answer and **Stop** at the
bottom of the screen. **Lists** in the top bar goes back to the lists, and
**Mount** opens the mount settings and the address of DeepskyLog (default
`https://test.deepskylog.org`, where the new DeepskyLog runs until it replaces
the old site on www.deepskylog.org).

A web page can't open the raw network connection a mount expects, so the
page's GoTo button is a link the app takes:

    dslgoto://goto?name=M%2031&ra=10.68458&dec=41.26875&epoch=J2000

RA and declination are in degrees. `epoch=J2000` is used for deep-sky objects,
and `epoch=date` for planets, comets, asteroids and the Moon (DeepskyLog's
apparent position at the object's time in the list). The app converts the
position to the equinox the mount expects (setting: *of date (JNow)* or
*J2000*). The same link opened in Chrome shows the object in the app with a
GoTo button, without slewing.

Everything else is the website itself: Log it, Quick note, the charts, the red
night mode, the offline saving of a list (service worker), uploading a
drawing, and downloading a list's exports (to Downloads, e.g. the `.skylist`
for the Nexus's microSD card).

## Logging in

With a password: on DeepskyLog's login page in the app, as on the website.
The app keeps the session.

With Google or GitHub: Google refuses to log in inside an app's web view, so
the app opens the login in the browser (a Custom Tab), on DeepskyLog's
`/app/login` (`AppLoginController`). After the login, that page hands a
one-time code back to the app through `dslgoto://login?code=…`, and the app
redeems it in the web view (`/app/login/redeem`), which logs you in there. As
in OAuth for apps (PKCE, RFC 7636), the app first sends the SHA-256 of a
secret of its own and redeems the code with that secret. Another app that
catches the link therefore can't use the code. A code is valid for 5 minutes
and only once.

## Mount drivers

`mount/MountDriver.kt` is the interface the app uses (`connect`, `position`,
`goTo`, `stop`, and optionally `target` and `epoch`). Each protocol is a driver
of its own, chosen under **Mount** (`MountProtocol`):

| Protocol | Driver | Mounts | Default address |
|---|---|---|---|
| LX200 over WiFi (`LX200_TCP`) | `Lx200Driver` | Nexus DSC / DSC Pro, OnStep, SkyFi and other LX200 adapters | 10.0.0.1:4060 |
| Celestron over WiFi (`NEXSTAR_TCP`) | `NexStarDriver` | Celestron mounts with the SkyPortal WiFi module (NexStar hand control protocol) | 1.2.3.4:2000 |
| iOptron over WiFi (`IOPTRON_TCP`) | `IoptronDriver` | iOptron mounts with the command language of 2017 and later: HAZ, HAE, CEM, GEM (built-in WiFi of the Go2Nova 8409 hand control, or StarFi) | 10.10.100.254:8899 |
| ASCOM Alpaca (`ALPACA`) | `AlpacaDriver` | A mount behind ASCOM Remote, or one that speaks Alpaca itself | (yours):11111, device 0 |

- **LX200**: `:Sr`, `:Sd` and `:MS#` slew, `:GR#`/`:GD#` read the position,
  `:Gr#`/`:Gd#` the target, `:Q#` stops. Only this one has been tried on a
  real mount (the Nexus DSC Pro).
- **NexStar**: `Kx` checks the protocol, `J` the alignment, `e` reads and
  `r` slews (precise positions as fractions of a turn in hexadecimal), `M`
  cancels the GoTo. Sky-Watcher's SynScan hand controls speak the same
  commands, but there is no driver yet for the SynScan WiFi adapter itself,
  which speaks the motor protocol.
- **iOptron**: iOptron's RS-232 Command Language (version 3.10), as INDI's
  iOptron v3 driver speaks it. `:MountInfo#` gives the model (4 digits without
  `#`; 0035 is the HAZ31), `:GLS#` the status (a parked mount is refused),
  `:GEP#` the position, `:SRA` and `:Sd` set the target in 0.01″, `:MS1#`
  slews, `:Q#` stops. A mount in iOptron's "special mode" (model 8xxx or
  9xxx, which only knows axis commands) is refused with a message.
- **Alpaca**: HTTP on the device's `/api/v1/telescope/{device}/…`. The mount
  says which equinox it works in (`equatorialsystem`), which then overrides
  the setting. The app turns tracking on before a slew, refuses a parked
  mount, and never disconnects the device, which other programs may share.
  It talks HTTP over its own socket (`AlpacaHttpClient`): the release build
  allows no plain HTTP for the web view.

LX200, NexStar and iOptron mounts don't say whether they expect J2000 or the equinox of
the date; the setting chooses (default of the date).

To add a mount, add a `MountProtocol` entry and a driver class, and a case in
`MountDrivers.create()`. The serial protocols read from a `MountTransport`
(`TcpTransport` now), so one of them over Bluetooth or a USB serial line only
needs another transport.

The app opens a new connection for every command and closes it afterwards,
so SkySafari can stay connected to the mount: with the Nexus DSC Pro, both
work side by side.

### Command log

Under **Mount**, the command log shows the last commands the app sent (→),
the mount's answers (←) and the app's notes (·): the target before and after
the conversion to the mount's equinox, the target the mount holds after a
GoTo (when it tells: a mount that does not answer that question is not asked
again until the app restarts), and the outcome. Control characters show as
`\xNN`. **Copy** puts the log on the clipboard, for a mail or an issue.

The WiFi of the Nexus has no internet, so Android keeps mobile data as the
default network. `WifiSocketConnector` therefore opens the socket on the WiFi
network itself: without that, the connection to 10.0.0.1 would go out over
mobile data.

Android 17 blocks connections to the local network for apps that target it,
unless the app has the permission `ACCESS_LOCAL_NETWORK` (shown as Nearby
devices): without it the connection just times out. The app asks for it before
its first command to the mount.

## Build and run

Requirements: Android Studio (SDK in `~/Android/Sdk`) and JDK 17 or newer.

    cd deepskylog-goto
    ./gradlew testDebugUnitTest     # unit tests: the drivers, the log, precession, link
    ./gradlew installDebug          # install on the connected phone/tablet (adb)

Or open this folder in Android Studio and press Run.

## Testing without a telescope

On the computer, run a fake mount with `nc -lk 4060`. In the app, under
**Mount**, enter the computer's IP address and tap **Test the connection**, or
GoTo on a page: the LX200 commands (`:GR#`, `:Sr…#`, `:Sd…#`, `:MS#`, `:Q#`)
show up in the terminal. Netcat doesn't answer, so the app reports a time-out
after 3 s. Type an answer in the terminal (`12:00:00#`) to see it arrive in
the command log.

For Alpaca, the ASCOM Alpaca simulators (ASCOM's OmniSim, from
https://github.com/ASCOMInitiative/ASCOM.Alpaca.Simulators) include a
telescope on port 32323, device 0.

From the computer, a link can be sent to the phone directly:

    adb shell am start -a android.intent.action.VIEW -d 'dslgoto://goto?name=M%2031&ra=10.68458&dec=41.26875&epoch=J2000'

## Testing against DeepskyLog on the computer

The debug build also allows plain http. With the phone on USB:

    adb reverse tcp:8000 tcp:80

Then, under **Mount**, set the address of DeepskyLog to
`http://localhost:8000`: the phone's port 8000 now leads to the computer's
web server. Logging in with Google only works on the real site, because
Google only accepts its own registered return addresses.

## Licence

GPL-3.0, as DeepskyLog: see `LICENSE`.
