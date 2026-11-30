<p align="center"><img src="docs/images/icon.png" width="128" height="128" alt=""></p>

<h1 align="center">Vasistas</h1>

<p align="center">The remote console and virtual media of the HP ProLiant MicroServer Gen7 Remote Access Card, on a current computer.</p>

<p align="center"><sub><i>Vasistas</i> is French for a small pane in a door or window that opens on its own.
The word comes from the German "Was ist das?" ("What is that?").</sub></p>

HP's Remote Access Card for the MicroServer Gen7 still does its job: it shows
the server's screen, types on its keyboard and lends it a CD/DVD drive over
the network. The software that comes with it no longer runs. This app signs
in to the card, runs the card's own console and virtual media viewers on
Java 21 or newer, and works around what broke: no Java Web Start, no browser
plug-in, no Java 8, and no security settings lowered for the whole computer.
It also adds what HP's console never had: copy and paste, and typing that
follows the remote machine's keyboard layout. On a Mac it is an app with its
own Java inside.

![The app's console window, with an Ubuntu ISO mapped as the server's CD/DVD drive](docs/images/console.png)

<sub>The app's own console window (a preview) on a demo screen. The status
bar shows the ISO the server is reading and the console's encryption.</sub>

## Problems it solves

- **HP's viewers need Java Web Start, which is gone.** The card's web page
  starts its viewers through Java Web Start files written in 2010 for Java
  1.4 to 6. Java Web Start was removed in Java 11, and browsers dropped Java
  long before that. The app runs HP's viewers, downloaded from your card, on
  a current Java. The old settings they need apply to the viewer's own
  process only.
- **ISOs can't be mounted from a Mac or a 64-bit system.** HP's virtual
  media viewer reads disks through a native library that the card has only
  for 32-bit Windows and Linux. The app swaps in a pure-Java library for
  image files, so any computer can lend the server an ISO or a floppy image,
  including a Mac with Apple Silicon.
- **The keyboard layout is wrong.** HP's console sends key positions from
  Windows PC tables, so typing from a Mac, or with a layout such as French
  AZERTY, gets many characters wrong. The app types each character the way
  the remote machine's layout needs it: US, French, German or UK, chosen in
  the Keyboard menu.
- **There is no copy and paste.** HP's console has no clipboard. The app
  pastes text by typing it on the remote keyboard, copies the text on the
  remote screen through text recognition, and copies screenshots to the
  clipboard or saves them as PNG files.
- **Browsers refuse the card's HTTPS.** The card speaks only SSLv3 and TLS
  1.0, so people end up using its web page over plain HTTP, password
  included. The app speaks the card's TLS 1.0 with its forward-secret suites
  and accepts only the key it saved for your card. `secure` can give the
  card a key of its own, with a certificate that this app issues.
- **Launch files expire.** The card's launch files carry a one-time sign-in
  that expires within minutes. The app signs in for you, fetches fresh
  launch files and signs out when the viewer closes.
- **HP's console window crashes on a Mac with current Java**, in its menu
  bar. The app fixes that crash. It also offers its own console window as a
  preview, with a toolbar, sharp or smooth scaling, macOS full screen and a
  status bar.

## Compatible card

- **Card:** HP ProLiant MicroServer Remote Access Card Kit, option part
  615095-B21 (spare part 624877-001).
- **Servers:** HP ProLiant MicroServer Gen7 N36L, N40L and N54L.
- **Inside:** an ASPEED AST2050 chip running Avocent's MergePoint EMS
  firmware. The app was checked with firmware 1.4.
- **Network:** the card has its own network port. Its web page answers on
  HTTP port 80, which can't be turned off, and on HTTPS port 25669 (SSLv3
  and TLS 1.0 only; port 443 is closed). The console and virtual media use
  TCP port 2068. The card also offers IPMI 2.0 on UDP port 623 and SSH with
  a SMASH command line, which this app doesn't use.
- **Viewers:** the card serves HP's console (`avctKVM.jar`) and virtual
  media viewer (`avctVM.jar`) under `/software/`. The app's own console
  window is written for the console jar of 342,825 bytes with SHA-256
  `201a15d99d7010f3fb9a3caba8b58226a8b6cf252be4253fcd998aa72162c45a`. With
  any other version, the app says so and opens HP's window instead.

Other cards with Avocent's firmware might work, but none has been tried. The
app starts only the viewers of this card, never other programs that a
launch file names.

## Install

### macOS

The app carries its own Java runtime, so there is nothing else to install.
Open the disk image (`Vasistas-1.0.0.dmg`, from the
[latest release](https://github.com/qberdugo/vasistas/releases/latest) or
built with `package.sh` below) and drag **Vasistas** to Applications.

- The app is signed ad hoc, not with an Apple developer account, so macOS
  blocks a downloaded copy the first time. Try to open it, then click
  **Open Anyway** in System Settings ▸ Privacy & Security.
- The first time the app reaches the card, macOS asks whether it may find
  devices on your local network. Allow it, or the app can't reach the card.
- A disk image built on a Mac with Apple Silicon runs only on Apple Silicon.
  For an Intel Mac, build it on an Intel Mac.

### Other systems

`vasistas.jar`, from the
[latest release](https://github.com/qberdugo/vasistas/releases/latest) or
built below, runs wherever Java 21 or newer does:

```
java -jar vasistas.jar kvm --host CARD
```

Linux and Windows should work, but only macOS has been tested.

### Build from source

```
git clone https://github.com/qberdugo/vasistas.git && cd vasistas
JAVA_HOME=/path/to/jdk ./build.sh     # writes build/vasistas.jar and runs the tests
JAVA_HOME=/path/to/jdk ./package.sh   # macOS: build/package/Vasistas.app and a .dmg
```

Both need a JDK 21 or newer. `build.sh` fetches FlatLaf once from Maven
Central and checks it against a pinned SHA-256. `package.sh` needs macOS and
the JDK's `jlink` and `jpackage`. Set `RAC_VERSION` to change the version
(1.0.0 by default).

## Use

### The app

Open the app. It asks for the card's address, the one you would type in a
browser to reach the card's web page, then opens the console or the virtual
media window. It
asks for the card's user name and password, signs in, and signs out when the
window closes. It remembers the address and the user name, but never the
password. If the window can't open, the app comes back with the last lines
of what went wrong.

<p align="center"><img src="docs/images/start-window.png" width="470" alt="The app's start window, asking for the card's address"></p>

**Use this app's console window** picks the app's own window over HP's.

### Mounting an ISO

1. Click **Open Virtual Media** (or run `vmedia` on the command line) and
   sign in.
2. In HP's Virtual Media Session window, click **Add Image...**, choose the
   ISO, then tick **Mapped** on its row. The server sees a read-only CD/DVD
   drive.
3. Keep that window open while the server uses the ISO. Closing it ejects
   the ISO.

In the app's console window, **Server ▸ Open Virtual Media** opens the same
window, and the status bar shows what the server reads. Click it for the
card's drives:

![The virtual media status in the console's status bar](docs/images/media-panel.png)

To boot from the ISO, restart the server and press F11 at HP's startup
screen for the boot menu. A Mac keeps F11 for itself, so send it from the
console: **Keyboard ▸ Send ▸ F11** in HP's window, or **Send Keys ▸ F11** in
the app's window.

### Command line

```
java -jar vasistas.jar kvm --host CARD                    # the remote console
java -jar vasistas.jar kvm --host CARD --console modern   # in the app's own window
java -jar vasistas.jar vmedia --host CARD                 # virtual media
java -jar vasistas.jar help                               # every command and option
```

With the macOS app, run `/Applications/Vasistas.app/Contents/MacOS/Vasistas`
instead of `java -jar vasistas.jar`.

`CARD` is the card's address. The app asks for the password on the terminal
without echo, or in a window. `--user` or `RAC_USER` sets the user name, and
`RAC_PASSWORD` can carry the password for scripts. The other commands:

- `cert` shows the certificate the card presents and the key saved for it.
- `secure` gives the card a key of its own. The card makes the key, the app
  issues its certificate and saves the key as verified. It asks before each
  change. The card restarts, but the server keeps running.
- `forget` forgets the key saved for a card, for example after a factory
  reset.
- `encryption [status|on|off]` shows or changes whether the viewers encrypt
  their connections.
- `jars` downloads the card's viewer jars, or imports copies you already
  have.
- `probe` saves the card's own launch and power page code, for development.

`help` lists every option, such as `--remote-layout us|fr|de|uk` and
`--debug`, which shows the errors HP's viewers hide.

### Files

- **Saved keys:** `known-cards` in `~/Library/Application Support/vasistas`
  on macOS, `%APPDATA%\vasistas` on Windows and
  `~/.config/vasistas` elsewhere (or the folder in `RAC_CONFIG`).
- **HP's viewer jars and debug logs:** `~/Library/Caches/vasistas` on
  macOS, `%LOCALAPPDATA%\vasistas` on Windows and
  `~/.cache/vasistas` elsewhere (or `RAC_CACHE`).
- **Settings** such as the card's address, user names, the keyboard layout
  and window positions are kept in Java preferences under `net/noumezon/rac`.

## The app's console window (preview)

`--console modern`, `RAC_CONSOLE=modern` or the box in the start window
shows the console in a window that this app draws around HP's session. HP's
code still runs the session, decodes the picture and encodes the keyboard
and mouse. HP's window stays the default until the remaining live checks
are done.

- **Toolbar:** keys your computer keeps for itself (Ctrl+Alt+F1 and so on),
  paste as typing, copy the text on the screen, screenshots as PNG files or
  to the clipboard, Fit, 100% and 200% with sharp or smooth scaling, full
  screen, and refresh.
- **Status bar:** the connection's state, the remote resolution, frames per
  second and whether the console's connection is encrypted. When the app
  signed in, it also shows the virtual media window opened from the
  console: the image in each drive, a light that flickers while the server
  reads, and the read speed. Mapping stays in HP's media window. The app
  can't tell whether the server's system mounted the disc, but `lsblk -f` on
  the server can.
- **Full screen** is macOS's own on a Mac. In full screen, the toolbar shows
  while the pointer rests at the top edge.
- **Keyboard:** typing follows the remote machine's layout, chosen in the
  Keyboard menu or with `--remote-layout`.
- **Server menu**, when the app signed in: Power On, Power Off, Power Cycle,
  Reset, and Open Virtual Media. The console asks the app that started it,
  which holds the sign-in, so the console never gets the password.
- The window remembers its position, size, zoom and toolbar.

**Copy Text** reads the remote screen, which reaches the app only as video,
and puts its text on the clipboard, with its columns and blank lines. Its
window shows the text for picking out a part. Check what you copy:
recognition can miss or mistake characters.

![Copy Text over the console: a login screen, read back as text and copied to the clipboard](docs/images/copy-text.png)

Two safety rules apply:

- **Every power command asks first**, in a window of the launching app, with
  Cancel as the default. The card has no command that shuts the server down
  cleanly, so Power Off, Power Cycle and Reset stop the server without
  shutting its system down, and unsaved work on the server is lost.
- **Ctrl+Alt+Del asks first**, in both console windows. At a Linux text
  console, it restarts the server.

## Security

- The card speaks only TLS 1.0. The app uses its two forward-secret AES
  suites and accepts only the key saved for the card. The first connection
  saves the key the card presents, and `secure` replaces it with a key whose
  certificate this app issues, saved as verified.
- "Verified" means the app is talking to the real card. It does not mean
  requests can't be tampered with: the card accepts insecure TLS
  renegotiation (CVE-2009-3555), so someone on your network could slip a
  request in ahead of the app's.
- HP's viewers can only use 3DES with the card's key. `encryption` shows or
  changes whether they encrypt at all. With encryption on, the app checks
  that the viewers' connections present the card's saved key.
- The app never saves the password and never puts it on a command line. HP's
  viewers get only the launch file's one-time sign-in, through their
  standard input. The settings they need for old TLS apply to their own
  process only.
- A card with no HTTPS port is reached over plain HTTP, unencrypted.

## Status

Checked on a real card (firmware 1.4) from a Mac with Apple Silicon and
Java 27:

- signing in over HTTPS with the card's key pinned, and `cert`;
- HP's console window and the app's: the picture, scaling, full screen,
  typing with a French layout, paste, Copy Text, screenshots, and an
  encrypted connection with the card's key checked;
- HP's virtual media window, mapping an Ubuntu ISO;
- the packaged macOS app, opened from its start window, and the power
  confirmation of the console's Server menu, answered with Cancel.

Covered by tests against fake cards and consoles, but not yet checked on a
card:

- `secure`, and the `encryption` command and the virtual media viewer's
  encryption;
- in the app's console window: the power commands themselves, the virtual
  media status, the pointer on a graphical screen, and the read-only status
  when another session holds the console;
- Linux and Windows.

Limits: virtual media maps image files only, not the computer's own drives.
Copy Text uses macOS's text recognition, or Tesseract, which must be
installed, on other systems. It can skip a short value standing alone, such
as a single digit.

## Development

`./build.sh` compiles against `src/stubs`, which hold only the signatures of
the HP classes the code names, and runs the tests with a small runner and no
test framework. Set `RAC_TEST_VENDOR_KVM` and `RAC_TEST_VENDOR_VM` to the
card's `avctKVM.jar` and `avctVM.jar` to also run the tests against HP's
classes. Some tests open loopback ports and draw windows off screen; no
window appears.

The README's pictures are drawn by `DocScreenshots`, from a demo screen,
fake card and fake console. It needs a display but shows no window:

```
java -Dapple.awt.UIElement=true -cp build/test-classes:build/classes:build/stubs \
    net.noumezon.rac.DocScreenshots docs/images
```

[docs/how-it-works.md](docs/how-it-works.md) explains how the app works
inside.

## Legal

This project is not affiliated with or endorsed by HP, Hewlett Packard
Enterprise, Avocent or Vertiv. Product names are trademarks of their owners.

No HP code is in this repository or in the app. The app downloads HP's
viewer jars from your own card, keeps them in its cache, and changes a few
class references in memory as the classes load.

The app is under the MIT License (see [LICENSE](LICENSE)). The jar includes
FlatLaf, under the Apache License 2.0, whose text is in the jar as
`META-INF/LICENSE-FlatLaf.txt`. The macOS app also includes a Java runtime
built from OpenJDK, under the GNU General Public License version 2 with the
Classpath Exception, whose notices are in the app under
`Contents/runtime/Contents/Home/legal`.
