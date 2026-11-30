# How it works

These notes are for people who want to change the app or check what it
does. The [README](../README.md) covers using it.

## Layout

- `src/main/java/net/noumezon/rac`: the launcher (sign-in, TLS, launch
  files, HP's jars, the commands) and the viewer process's start-up.
- `src/main/java/net/noumezon/rac/kvm`: the console's keyboard, clipboard
  and screen text features, and the app's own console window.
- `src/main/java/net/noumezon/rac/hp`: the adapter that runs HP's console
  session behind that window. It is the only code that subclasses HP's
  classes.
- `src/main/java/net/noumezon/rac/vm`: the portable drive library for HP's
  virtual media viewer.
- `src/stubs`: the signatures of the HP classes the code names, so it
  compiles without HP's jars. The stubs are never packaged; at run time the
  real classes come from the card.
- `src/test`: the tests, their runner (`TestRunner`), fake cards and
  consoles, and the README's screenshot generator.

## Two processes

The launcher (`Main`) signs in to the card's web page, fetches a fresh
launch file (JNLP) and starts each viewer in a Java process of its own
(`ViewerMain`):

- HP's viewers call `System.exit` and expect to own their process.
- They need TLS 1.0 and 3DES, which current Java turns off. Only the
  viewer's process turns them back on (`ViewerTls`); the launcher's process
  allows TLS 1.0 and nothing older for its own connections (`CardTls`), and
  no Java installation's settings change.
- The launcher keeps the web session alive while a viewer runs
  (`KeepAlive`), since the card may tie the viewer's one-time sign-in to
  it, and signs out when the viewer closes.

The launch file reaches the viewer on its standard input, so its one-time
sign-in never shows in a command line or a file. Viewer output goes through
`Redactor`, which masks anything that looks like a credential. `Jnlp` parses
launch files without DTDs or external entities and accepts only the main
classes of this card's two viewers; the launcher also checks that a launch
file runs the viewer from the card it signed in to and connects to that
card.

## Reaching the card

The card's web server speaks SSLv3 and TLS 1.0 only, and no authority
vouches for its certificate. `CardTls` uses TLS 1.0 with the card's two
forward-secret suites (`TLS_DHE_RSA_WITH_AES_256_CBC_SHA` and
`TLS_DHE_RSA_WITH_AES_128_CBC_SHA`) and accepts exactly one public key per
card, kept in `known-cards` like SSH's `known_hosts` (`KnownCards`). The
first connection saves the key the card presents.

`secure` (`Enrollment`) gives the card a key of its own: the card makes the
key and a signing request, `CertificateIssuer` signs a certificate for it
with a key made for this one certificate and then dropped, the app uploads
the certificate and restarts the card's web server, and saves the new key
as verified once the card presents it. The app trusts the card's key, not
whoever signed its certificate.

## HP's viewer code

`VendorJars` downloads `avctKVM.jar` and `avctVM.jar` from the card's
`/software/` folder on first use and caches them per card. They are never
redistributed. `VendorClassLoader` defines HP's classes from the jars' bytes,
so their expired signatures are never checked, and renames a few class
references in the class files as they load (`ClassFileRewriter`):

- HP's Windows, Linux and Solaris drive libraries become
  `PortableDriveLibrary`, which serves ISO and floppy images, read-only, in
  pure Java. HP's OS helper becomes `PortablePlatform` in the three classes
  that pick a library, so they take the Linux branch on every system.
- The console's menu bar is based on `ConsoleMenuBar` instead of `JMenuBar`.
  HP's menu bar removes the F10 key's action from a keyboard map that the
  macOS screen menu bar doesn't create, and crashed; `ConsoleMenuBar`
  supplies an empty map.
- For the app's console window, HP's main builds the adapter's UI factory
  (`HpFactory`), whose windows (`HpWindow`, `HpFullScreen`) are never shown,
  and HP's video views decode into `FrameSource`s that the app's window
  reads.

`KvmEnhancer` adds the app's Keyboard menu to HP's console window.

## The keyboard

HP's console turns Java key events into USB HID key codes with tables
meant for Windows PC layouts. `KvmKeyboard` takes over typing: each
character is translated (`KeyTranslator`) into the keys the remote layout
needs (`RemoteLayout`: US, French, German, UK) and sent through HP's keyboard
channel (`KeyboardChannel`). Paste types the clipboard the same way, paced so
the server keeps up (`PacedSink`). Copy Text reads the screen with macOS's
Vision framework or Tesseract (`ScreenText`), then puts Vision's lines back
on the screen's rows and columns, blank rows included.

## The app's console window

`ConsoleWindow` knows the remote console only through `ConsoleEngine`: the
session's status, the picture, and keyboard and mouse input, with remote
pixels for coordinates and HID usages for keys. `HpEngine` is that engine
for HP's session; HP still runs the connection, the video decoding and the
input encoding. Before any window opens, `HpCheck` resolves every HP class,
method and constructor the adapter uses. The window is enabled only for the
console jar it was written for (its SHA-256 is in `ModernConsole`); with any
other jar, or when the check fails, the app says so and opens HP's window.

The Server menu and the virtual media status need the launcher's sign-in,
which the viewer never has. `ControlLink` connects the viewer to its
launcher: the launcher listens on the loopback address, hands the viewer a
random key on the first line of its standard input, and serves only the
first connection that presents it, with a fixed set of one-line requests.
Power commands are confirmed in the launcher's own window
(`LauncherControls`). A virtual media window opened from the console reports
what it serves (`MediaActivity`) over the same link, for the console's
status bar (`MediaIndicator`).

## Tests

`build.sh` runs `TestRunner`, which runs every test class it lists, or only
the classes named on its command line. There is no test framework. `FakeCard`
plays the card's web server over TLS 1.0, including the key enrollment and
restart. Tests that need HP's classes run when `RAC_TEST_VENDOR_KVM` and
`RAC_TEST_VENDOR_VM` point to the card's jars, and are skipped otherwise.
Tests that draw windows run in a child Java process, off screen.

`DocScreenshots` draws the README's pictures from a demo screen, a fake card
and a fake console.

## Packaging

`package.sh` builds a trimmed Java runtime with `jlink` (the modules that
`jdeps` finds for this app and HP's viewers: `java.base`, `java.desktop`
and `java.prefs`, with what they need), then a macOS app with `jpackage`,
signed ad hoc, and a disk image. The app's launcher sets
`jpackage.app-version`, by which the app knows it runs packaged; started
with no arguments and no terminal, it shows its start window
(`StartWindow`).
