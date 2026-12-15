<p align="center">
  <img src="icon.png" width="128" alt="GSM2SIP">
</p>

<h1 align="center">GSM2SIP</h1>

<p align="center">
Bridges Android phone to any SIP server as GSM Gateway
</p>

| Calls and messages | Link detail | Settings |
|--------|-----------------|----------|
| <img src="screen1.png" width="300"> | <img src="screen2.png" width="300"> | <img src="screen3.png" width="300"> |

## How It Works

A dedicated rooted Android phone with a local SIM card acts as a GSM-to-SIP gateway:

- **Inbound**: Someone calls the SIM's number → the phone places a SIP INVITE to the server while the GSM leg is still ringing → the server's `200 OK` answers the GSM call and the bridge starts, so the caller hears ringing until the agent is on the line
- **Outbound**: the SIP server sends an INVITE with `X-GSM-From: +<SIM-number>` and `X-GSM-To: +<destination>` → the phone dials the destination over GSM → audio is bridged back to SIP
- **SMS**: messages arriving on any SIM are forwarded to the server as SIP MESSAGE, and the server can ask the gateway to send one and be told what became of it — see [SMS over SIP](#sms-over-sip)

Audio is **digital in both directions** on a supported device: the agent's voice is
injected into the GSM uplink through the `incall_music` mixer, and the caller is
captured off the modem downlink. The phone's own microphone and speaker are muted
for the duration of the call, so there is no acoustic echo path. A Magisk module
disables Android's audio concurrency restrictions so capture and injection can run
at the same time. Devices without that path (see [Supported Devices](#supported-devices))
degrade to shared speaker/mic, which is lossy and prone to echo.

The call audio never goes through the phone's speaker or microphone. On every
supported phone the agent is put into the call, and the caller read out of it,
digitally, inside the modem or the audio DSP, while the phone itself stays
silent. Three chip families do it, each in its own way:

| Chip family | Verified on | Agent → caller | Caller → agent |
|---|---|---|---|
| Qualcomm | Poco X3 NFC (SM6150/SM7150), Redmi Note 7 Pro (MSM8953) | `incall_music` into the modem uplink | `VOICE_DOWNLINK`, `VOC_REC_*` |
| Samsung Exynos | Galaxy S10e (Exynos 9820) | played into the ABOX DSP in place of the mic | tapped off the ABOX downlink |
| Google Tensor | Pixel 7 (gs201) | `incall playback` → Telephony Tx | the AoC telephony-rx PCM, over root |

The S10e was listed here as impossible for a long time: its audio HAL has no
telephony path at all. It now works by going past the HAL, straight to the
DSP — see [The Galaxy S10e](#the-galaxy-s10e-past-the-hal-through-the-abox).
The Magisk module makes the app a privileged system app, grants what it needs
on a headless phone, and ships the root tools and the S10e's kernel module.

## Audio Codec

Selectable in Settings, defaulting to **G.722 only** (wideband, 16 kHz):

| Setting | Offered in SDP |
|---|---|
| G.722 only *(default)* | `9 101` |
| G.722 preferred, G.711 allowed | `9 8 101` |
| G.711 only | `8 101` |

Payload `101` is `telephone-event` (DTMF), offered in every mode. The app does
not consume in-band DTMF; it is advertised so the offer is complete, and RFC
2833/4733 events are neither sent nor relayed.

The default is G.722 alone because offering G.711 alongside it means servers
routinely pick G.711 and every call ends up narrowband regardless of what both
ends support.

An answer carries exactly one voice payload type, chosen from the offer: G.722
and "both" accept `9` then `8`, while G.711-only accepts `8` then `9`.  A
PCMA-only offer in G.722 mode is therefore answered with PCMA (`8 101`) rather
than failing the call.  A peer that offers neither 8 nor 9 gets `488 Not
Acceptable Here`.  PCMU (payload 0) is not implemented and is never offered.

## Supported Devices

| Device | SoC | Agent → caller | Caller → agent | Status |
|---|---|---|---|---|
| Redmi Note 7 Pro (`violet`) | Qualcomm SM6150, WCD9375 | digital, via `incall_music` → `Telephony Tx` | digital, via `VOICE_DOWNLINK` | **fully working** |
| Xiaomi Poco X3 NFC (`surya`) | Qualcomm SM6150/SM7150, WCD9375 | digital, via `incall_music` → `Telephony Tx` | digital, via `VOICE_DOWNLINK` | **fully working** on LineageOS and MIUI 14 |
| Google Pixel 4a (`sunfish`) | Qualcomm SM7150 | — | — | contributed support; not verified here |
| Google Pixel 7 (`panther`) | Google Tensor G2 (gs201), AoC audio DSP | digital, via `incall playback` → `Telephony Tx` | digital, via `tinycap` on the AoC telephony-rx PCM (root) | **working** on LineageOS 24 (Android 17), verified on live VoLTE calls |
| Samsung Galaxy S10e (`beyond0lte`) | Exynos 9820, CS47L93 | digital, played into the ABOX in place of the mic | digital, tapped off the ABOX downlink | **working** on LineageOS 23.2, with `abox_pos.ko` |
| Nokia 6.1 Plus (`sdm636`) | Qualcomm Snapdragon 636/660 | no path | digital | not usable |
| OnePlus 9R (`lemonades`) | Qualcomm SM8250 (`kona`) | digital, via `incall_music` → `Telephony Tx` | digital, via `VOICE_DOWNLINK` / `VOC_REC_DL` | both directions verified on LineageOS 24; see [kona](#oneplus-9r-kona) |
| OnePlus 6T (`fajita`) | Qualcomm SDM845, WCD9340 | digital, via `Incall_Music` (PCM over root) | digital, via `VOC_REC_DL` (PCM over root) | both directions verified on LineageOS 22.2 over VoLTE, SIM slot 1 only; see [sdm845](#oneplus-6t-sdm845) |
| Motorola Edge+ 2023 | Qualcomm SM8550 (`kalama`), Snapdragon 8 Gen 2 | digital, via `incall_music_uplink` → `Telephony Tx` | digital, via `VOICE_DOWNLINK` | contributed; two-way audio reported working on LineageOS 22, not verified here |
| Samsung Galaxy A10 (`a10`, SM-A105FN) | Exynos 7884 (`exynos7884b`) | Samsung CALLFWD audio route | `VOICE_DOWNLINK` | contributed; outbound calls verified on stock Android 11, `A105FNXXS8CVH1` |

**The Redmi Note 7 Pro is the reference device and works fully**: G.722 wideband
in both directions, entirely through the modem, with the handset's own microphone
and speaker muted for the whole call.

The Nokia 6.1 Plus is the useful negative case: its audio policy routes
`Telephony Tx` but declares no `incall_music` mixPort to feed it, so there is
nothing to inject into. A Qualcomm chip is necessary but not sufficient — the
policy check in `tools/check-device` settles this without root.

The profile is chosen by the **chip, not the phone's name**: the gateway reads
`ro.board.platform`, the SoC model and `/sys/devices/soc0`, so any
SM6150/SM7150 phone gets it whatever its ROM calls it — Mi 9T / Redmi K20,
Mi Note 10, Redmi Note 7 Pro and the rest of that family (only the Poco X3 NFC
is verified on live calls).  MIUI reports the board as the codename (`surya`)
where LineageOS reports the platform, which is why matching by board name alone
was not enough.  Phones on other chips — the Snapdragon 720G (SM7125) in the
Redmi Note 9 Pro / Poco M2 Pro, for one — fall back to the generic profile until
one is tested.

**The Pixel 7 is the first non-Qualcomm phone that works.**  Tensor's SoC is
Samsung-derived, but its audio runs on Google's own AoC DSP, whose audio policy
has the telephony routes the Exynos S10e lacks — the ones Call Screen uses.
Injection goes through the policy like on Qualcomm (`incall playback` →
`Telephony Tx`, stereo, `incall_music` set before the track exists).  Capture
does not: every AudioRecord route lands on the AoC's `incall-capture1`
stream, which reads exact zeros, so the profile reads the caller straight from
the telephony-rx PCM (`Incall Capture Stream0` = DL, pcm20, 48 kHz) with
`tinycap` over root and decimates it to 16 kHz.  `Incall Mic Mute` and
`Incall Sink Mute` take the handset out of the call without cutting the
injected audio.  Privileged apps run in a version-dependent SELinux domain
(`priv_app` up to Android 16, `priv_app_36` on Android 17), which Magisk 31.1
does not yet let reach its socket - the module carries a `sepolicy.rule`
covering both, and its `post-fs-data.sh` applies the rule live on devices
without preinit storage, without which the app has no root.

### Choosing a device

Support is a property of the **vendor image, not the chip**.  Everything the
SM6150 profile relies on — the `incall_music` mixer, the `VOC_REC_*` capture
routing, the `voice_extn` `vsid`/`call_state` interface — is generic Qualcomm
audio, confirmed working on two Snapdragon 600/700-series parts (MSM8953 and
SM6150). The Nokia 6.1 Plus is Snapdragon 636/660 and shares the family, yet has
no injection path at all, which is the point: check the policy, do not infer
support from the model number.

Anything below Android 12 is out of scope — the APK requires API 31. The
Galaxy S4 Mini (MSM8930) profile was removed on that basis; a handset it had
matched now selects `Generic Qualcomm`, which does **not** silence the handset
microphone. If one somehow runs this build, treat the echo as "unsupported",
not "misconfigured".

Check a candidate:

```bash
tools/check-device.sh [adb-serial]     # Linux
tools\check-device.ps1 [adb-serial]    # Windows
```

The two are independent implementations of the same checks and agree on the
verdict, though the wording and colour differ by platform. Pass a serial
whenever more than one device is attached; without one the script refuses
rather than guessing. Exit `0` supported, `1` checked and not usable, `2`
could not check — no device, wrong serial, or `unauthorized`, which is worth
distinguishing from a real negative result.

The audio-policy check needs no root, so a phone can be vetted before rooting
it.  The HAL and mixer checks need Magisk with Superuser access set to
"Apps and ADB". A device with no `su` at all cannot run those two sections;
that is a property of the handset, not a permission problem.

What has actually been checked so far:

| Device | SoC | Vendor | Result |
|---|---|---|---|
| Redmi Note 7 Pro | Snapdragon 660 (MSM8953) | Xiaomi (LineageOS 16) | fully working, verified on live calls |
| Redmi Note 7 Pro | Snapdragon 660 (MSM8953) | Xiaomi (Android 10) | policy checks pass; unrooted, so untested end to end |
| Poco X3 NFC | SM6150/SM7150 | Xiaomi (MIUI) | fully working, verified on live calls |
| Nokia 6.1 Plus | Snapdragon 636/660 | HMD (LineageOS 14) | no `incall_music` mixPort — no injection path |
| Pixel 4a | SM7150 | Google | recognised by the check, used by a contributor |
| Pixel 7 | Tensor G2 (gs201) | LineageOS 24 | fully working, verified on live VoLTE calls (both directions digital, SMS both ways) |
| Galaxy S10e | Exynos 9820 | LineageOS 23.2 | working with `abox_pos.ko`, verified on a live call |
| POCO C65 | MediaTek Helio G99 (mt6768) | Xiaomi (Android 15) | policy exposes an `incall_music` port; unrooted, so undetermined |
| OnePlus 9R | SM8250 (kona) | LineageOS 24 | both directions verified on a live call |
| OnePlus 6T | SDM845 | LineageOS 22.2 | inbound and outbound calls verified over VoLTE, two-way audio |
| Motorola Edge+ 2023 | SM8550 (kalama) | LineageOS 22 | contributed; two-way audio reported working, no mixer controls needed |

### OnePlus 9R (kona)

LineageOS 24 reports the platform as `kona`, not `sm8250`. The profile
matches that platform only together with the `lemonades` codename
(`ro.lineage.device`, the fingerprint, or `Build.DEVICE`/`BOARD` when a
ROM puts the codename there). On the 9R nightly, `Build.DEVICE` is
`OnePlus9R` and `Build.BOARD` is `kona`, so a device/board check alone
would miss the phone that was tested. The app cannot read
`ro.lineage.device`, and `Build.FINGERPRINT` on this nightly is the
vendor `OnePlus9R_IND` string, so the match also accepts models
`LE2100` and `LE2101`. Other SM8250 phones stay on
`genericQualcomm()`. `genericQualcomm()` left the playback track mono, and the
stereo-only `incall_music_uplink` mixPort then sent it to the speaker at 20%
media volume, which is why the caller heard the agent barely. The profile
opens a stereo track onto Telephony Tx, cuts the handset with
`Speaker_Mute_Switch` (not the voice-TX path — zeroing `TX DEC` drops the
uplink on this codec), and lets the stream sit at full scale with unity
gain. The room mic is muted through Telecom and `AudioManager`, not the
mixer: closing `TX_AIF1_CAP Mixer DEC1/DEC2` kills `incall_music_uplink`
on this codec, and muting `STREAM_VOICE_CALL` does the same. `TX_DEC`
volume is left alone. Caller → agent is `VOICE_DOWNLINK` on MultiMedia9
with `Voc Rec Config` 2. Verified on a live call: the caller heard the
agent, and the rooted phone's mic did not leak.

Everything the working profile depends on is generic Qualcomm audio, so other
Qualcomm phones are plausible candidates — but the deciding factors live in the
vendor image, which is exactly what the script above inspects.  A new device
still needs a `DeviceProfile` entry: the mixer names are generic, the front-end
the playback track lands on is not, and the `Mixer BEFORE/AFTER` lines logged
around each call show which one it is.  An unrecognised Qualcomm device falls
back to `genericQualcomm()`.

### OnePlus 6T (SDM845)

The 6T's audio policy has no `incall_music_uplink` mixPort, so the HAL is left
out and the call is reached over two PCMs it never opens: agent → caller on
`MultiMedia2` (PCM1) through `Incall_Music` into the modem uplink, and
caller → agent on `VOC_REC_DL` through `MultiMedia9` (PCM27). Both were
verified on a live VoLTE call. The handset's mic (`DEC7`/`DEC8`) and earpiece
(`RX0`) are turned down in the codec, outside the DSP, so neither tap is
affected. SIM slot 1 only: it uses `VoiceMMode1` = `Incall_Music`, while a
slot 2 call uses `VoiceMMode2` and would need `Incall_Music_2`.

Any SDM845 phone picks this profile up through `ro.board.platform` or
`Build.BOARD`; only the 6T is tested. Because capture runs over raw PCMs
rather than `AudioRecord`, the Magisk module leaves PermissionController alone
on this chip — see [Magisk Module](#magisk-module).

### Motorola Edge+ 2023 (Kalama)

Snapdragon 8 Gen 2 (`kalama` / SM8550) uses Android's dedicated
`incall_music_uplink` output route, with no Kona-specific mixer controls: those
do not exist on the Kalama audio HAL. Contributed and reported working on
LineageOS 22, not verified here.

### Samsung Galaxy A10 (Exynos 7884)

The A10 profile matches only the tested stock firmware. It waits for Samsung to
confirm the call audio route before opening downlink capture, and releases
capture before restoring the route: an earlier build could crash the Samsung
audio service while capture was reading during a route change. Media volume
controls the gain of the injected speech, so the profile temporarily raises it
during the bridge and restores the previous level at teardown. Incoming cellular
calls and other A10 variants and firmware builds need hardware verification.

### Which profile gets selected

`DeviceProfile.detect()` keys on the **SoC**, not the model, and reads it in
this order: `ro.board.platform`, then `ro.soc.model`, then `ro.product.board`.
`ro.board.platform` is first deliberately. `ro.product.board` is a build
property the ROM vendor chooses, and the same Redmi Note 7 Pro reports `sm6150`
on one ROM and `violet` — the product codename — on another. Matching on board
alone silently demoted it from `sm6150()` to `genericQualcomm()`, which costs
MultiMedia5, the `voice_extn` call_state announcement and the mic mute, while
logging nothing: every mixer command ends in `2>/dev/null`, so a control that
does not exist looks like one that worked. `ro.soc.*` is no substitute for
`ro.board.platform` either — it only exists from Android 12, and was empty on
the Android 10 build of the same phone.

Selections are logged at start-up as `Detecting device: …` and
`Selected profile: …`.

Getting digital capture on a Qualcomm device depends on one thing that is easy
to miss.  The HAL gates in-call recording — and the per-session voice mutes —
on `voice_is_call_state_active()`, and on LineageOS that flag is never set:

```
voice_extn: update_call_states is_call_active:0 in_call:1, mode:2
```

`MODE_IN_CALL` is set and the modem's voice session is running, yet every VSID
stays `CALL_INACTIVE`, so `VOICE_CALL`, `VOICE_DOWNLINK` and the `VOC_REC_*`
mixers all return silence.  The app announces the call itself
(`vsid=<hex>;call_state=2`) before opening `AudioRecord`.

### The Galaxy S10e: past the HAL, through the ABOX

The S10e's audio HAL has no telephony path at all:
`audio_policy_configuration.xml` declares three mixPorts (`deep`, `fast`,
`primary`) and no telephony device, and `audio.primary.universal9820.so` has
no `TELEPHONY_TX`, no `incall_rec` usecases and no `call_state`/`vsid`
handling.  Through Android there is nothing to inject into and nothing to
capture from.

The call itself runs in the ABOX DSP, though, and its routing is all mixer
controls.  The gateway leaves the HAL out and drives the ABOX directly:

- **Agent → caller:** the agent plays into RDMA8, which is routed onto SIFS2,
  and the voice processor's two uplink inputs (`ABOX NSRC0`/`NSRC1`) are
  switched from the codec (`UAIF0`) to SIFS2.  The agent replaces the
  microphone inside the DSP.  SIFS2 has to be 24-bit, the width the voice
  processor's resampler expects from the codec; at 16 it buzzes.  And the
  agent goes in 10 dB down: the voice processor applies the mic gain to it,
  and at full level it clipped.
- **Caller → agent:** `ABOX NSRC5` taps SIFS0, where the downlink leaves the
  voice processor, into WDMA6.  The call volume is applied before that
  point, so the profile keeps it at 70%.
- **The phone itself** is silent for the call: both amps muted, the mic
  inputs turned down.  Neither is in the gateway's path.
- **Muting the mic through Android must not happen here**: the HAL mutes the
  whole voice uplink, the agent with it.

Both PCMs run at the call's codec rate (the ABOX converts), streamed by
`tools/tinypcm` as root.  The catch is that the calliope firmware never
reports a position for WDMA5-7, nor for RDMA6 during a call, so on a stock
kernel those PCMs time out after a second.  `tools/abox-pos` is a small
kernel module that reports the positions in the firmware's place; the
Magisk module loads it at boot.  It is built against the LineageOS 4.14
kernel and loads on every build of it: the layout it depends on is checked
at load, and a kernel that does not match is refused (the app then falls
back to the HAL, which on this phone means no call audio).

## Requirements

- **Device**: Qualcomm-based Android phone with Magisk root. The
  `voice_extn` `call_state` behaviour described under
  [Choosing a device](#choosing-a-device) was measured on LineageOS; another
  ROM's HAL may not need the workaround, or may need more. Verified end to end
  on a Redmi Note 7 Pro (LineageOS 16) and a Poco X3 NFC.
- **SIM**: SIM card with voice plan
- **Network**: Stable WiFi connection
- **Power**: Always connected to charger
- **Build host**: JDK 17+ (the minimum Android Gradle plugin 9.0 accepts), plus
  the Android SDK with platform `android-34` and build-tools `36.0.0` (AGP 9.0's
  default - it is not declared in the build file). Gradle 9.7.1 and AGP 9.0.0
  are resolved by the wrapper, so no local Gradle install is needed.

## What's new in 1.4.20

- **New device:** OnePlus 6T (`fajita`, Snapdragon 845 / WCD9340), on LineageOS
  22.2 over VoLTE, SIM slot 1 (#53, @sandeepkaza). Other SDM845 phones pick the
  same profile up; they are untested.
- **Root PCM capture no longer wedges the audio DSP:** capture is stopped with
  SIGINT, by pid, so `tinycap` closes the PCM itself instead of being killed
  with it open. Killing it left the AoC driver unable to stop the stream
  (`fail to STOP stream`), and every later call was silent from the caller's
  side until the DSP was reset (#55, @JoshRodd).
- **The gateway follows a VPN that comes up after it:** the network callback no
  longer excludes VPNs, so after a reboot the tunnel address replaces the Wi-Fi
  address in the SIP and SDP headers (#54, @sandeepkaza).
- **Digest authentication** answers `qop=auth` with a monotonic nonce count,
  reads quoted values containing commas, and follows the server's
  `algorithm` (`MD5`, `MD5-sess`, `SHA-256`, `SHA-256-sess`), so servers that
  insist on `qop` or a stronger hash no longer reject the REGISTER (#33).

## What's new in 1.4.19

- **New devices from contributors:**
  - Motorola Edge+ 2023 (Snapdragon 8 Gen 2, `kalama`), on LineageOS 22 (#49, #50, @SoniX213).
  - Samsung Galaxy A10 (SM-A105FN), outbound calls, on the stock `CVH1` firmware (#51, @gregyedlik).
  - OnePlus 9R (`kona`), on LineageOS 24 (#34, @Vallefor).
  - Xiaomi Mi 8 SE (SDM710/SDM670, TAS2557 smart-PA) (#42, @lossev1).
- **Starts before the first unlock:** the gateway comes up at
  `LOCKED_BOOT_COMPLETED`, with settings, SMS queues and the call log kept in
  device-protected storage, and the `RECORD_AUDIO` app-op is read correctly
  instead of being re-granted over a pinned mode (#37, #38, @arminsameti).
- **SIP:** a 200 OK is retransmitted until the ACK arrives (#40), and the client
  re-registers when the server's OPTIONS stop for three periods (#41, @bakwc).
  The RTP socket binds to the port the SDP advertises (#35).
- **Digest authentication** answers `qop=auth` and reads quoted values
  containing commas; servers that insist on `qop` no longer reject the
  REGISTER (#33).
- **Magisk module:** on SDM845 the module leaves PermissionController in place,
  since the call is captured over raw PCMs rather than `AudioRecord`; the
  sepolicy rule is applied live when a phone's Magisk has no preinit partition.

## What's new in 1.4.18

- **The Galaxy S10e works**, the phone this README used to call impossible: its
  audio HAL has no telephony path, so the gateway now drives the ABOX DSP
  directly. Both call directions are digital and the phone's own earpiece,
  speaker and mics are off for the call. On LineageOS 23.2, with the
  `abox_pos.ko` the Magisk module loads.
  See [The Galaxy S10e](#the-galaxy-s10e-past-the-hal-through-the-abox).
- **Three chip families**: Qualcomm, Samsung Exynos and Google Tensor.
- **New devices from contributors:**
  - Google Pixel 7 (Tensor G2), on LineageOS 24 / Android 17 (#27, @flamingspaz).
- **SMS:** a MESSAGE retransmitted over UDP is sent once, not once per copy,
  when the server sends no `X-SMS-Id` (#30).
- **Wi-Fi calling** shows as such in the network badge instead of `?` (#31).
- **gsm2sipd**, the gateway as a Linux daemon for phones running Mobian, now
  has a GNOME app: see [linux/](linux/README.md).

## Download

Prebuilt APK and Magisk module:
**[github.com/OriginStackHQ/GSM2SIP/releases](https://github.com/OriginStackHQ/GSM2SIP/releases)**

Install the Magisk module — it carries the APK as a privileged system app.
Building from source is only needed to change something; see below.

## Build

Linux:

```bash
chmod +x build.sh
./build.sh          # debug build
./build.sh release  # release build
```

Windows (PowerShell):

```powershell
.\build.ps1          # debug build
.\build.ps1 release  # release build
```

Both scripts locate the Android SDK, write `local.properties`, build the APK and
package the module. That file must have **no UTF-8 BOM** — with one, AGP reads
the key as `﻿sdk.dir` and fails with `SDK location not found` even
though the file looks right. The bundled scripts write it correctly; `ANDROID_HOME`
also works and takes precedence.

Outputs:
- `gsm2sip-magisk.zip` — Magisk module containing the APK, permissions, and audio tools (tinymix, tinycap). This is the only file you need to install.

The APK itself is architecture-independent, but `tinymix` is not: the ALSA
control ioctls encode the size of structs containing `long`, so an arm64 build
and an armeabi-v7a build speak different ioctl ABIs and neither works on the
other's kernel.  The module ships both and `install.sh` picks the matching one
at flash time.  Getting this wrong fails quietly rather than loudly — the wrong
binary is still marked executable, so it looks present while every mixer
command dies with `not executable: 64-bit ELF file`.

## Device Setup

Only the Magisk module needs to be installed — it includes the APK and handles all permissions automatically.

1. **Install Magisk module**: Copy `gsm2sip-magisk.zip` to device, install via Magisk Manager → Modules
2. **Reboot** the device — the module installs the APK as a privileged system app and grants all permissions on boot
3. **Set as default phone app**: Settings → Apps → Default apps → Phone app → GSM2SIP
4. **Configure SIP**: open Settings in the app (the gear, top right) and enter
   your SIP server address, port, username and password
5. **Own Number**: Enter each SIM's own number in strict international E.164
   format, e.g. `+4915112345678`. One field per SIM slot. The
   platform-published number is used when available; this field is the fallback
   for carriers that publish none. It is the inbound destination (`X-GSM-To`
   and the Request-URI user) and the source identity for SMS.
6. **Start**: the gateway registers and begins bridging calls; the header pill
   shows **Online** once registration succeeds (tap it to retry)

### What the SIP leg carries

- **Request-URI** — `sip:<gateway number>@<server domain>`, carrying the same
  strict `+E.164` value as `X-GSM-To`.
- **X-GSM-From** — the human caller, normalized to strict `+E.164`.
- **X-GSM-To** — the receiving SIM's number, strict `+E.164`.

The server can route from either the R-URI user or the mandatory `X-GSM-*`
headers; both name the same number.

## Quick start with callagent.pro

Once installed, you can use GSM2SIP instantly with a free
[callagent.pro](https://callagent.pro) registration. The account is a SIP
server that already knows how this gateway addresses calls and messages, so
there is nothing to write on the server side:

1. Register at [callagent.pro](https://callagent.pro) and create an extension.
2. Open the gateway's **Settings** and fill in the server, extension and
   password, plus the SIM's own number under **Own Number**.
3. Save. The gateway registers, and calls to the SIM reach your agent.

## The longer way: your own Asterisk

The gateway is server-agnostic and registers like a SIP client. This is the
minimum a server has to provide:

| Requirement | Value |
|---|---|
| Registration | digest auth; the gateway registers as a single contact (`expires=600`, refreshed every 60 s) |
| Codec | `G.722` (payload `9`); `101` telephone-event is always offered |
| Inbound call routing | `X-GSM-From` and `X-GSM-To`, both strict `+E.164`; R-URI user equals `X-GSM-To` |
| SMS routing | `X-SMS-From` and `X-SMS-To`, both strict `+E.164` |

The Request-URI user is the gateway number and matches `X-GSM-To`; the server
may route from either. An initial INVITE with no `m=audio` is refused with `488`
(no delayed-offer support), and an INVITE offering neither PCMA nor G.722 is
also refused with `488`.

Outbound, the server supplies the same pair: calls carry it as ARI/PJSIP
variables (or dialplan `PJSIP_HEADER(add,...)`), SMS as `X-SMS-*` headers.
The gateway's own SMS reports add `X-SMS-Id` and `X-SMS-Event` alongside the
two routing headers.

### Outgoing calls through the gateway

Both routing headers are mandatory. `X-GSM-From` identifies the SIM that must
place the GSM call, and `X-GSM-To` is the human destination. The Request-URI
only addresses the SIP account and is not used as a fallback.

The direction rule is the same for calls and SMS: inbound needs a dialplan
context, outbound offers two equal paths. Inbound calls route and `Dial()`
there; inbound MESSAGEs need a matching extension that answers `200`
(an ack sink is enough when the data is consumed over ARI). Outbound calls
work via dialplan `Dial()` or ARI originate; outbound SMS via dialplan
`MessageSend()` or ARI `sendMessage`. Both forms are shown below — pick per
direction, they mix freely.

```ini
exten => _X.,1,NoOp(Outbound via GSM gateway: ${EXTEN})
 same => n,Set(PJSIP_HEADER(add,X-GSM-From)=${SIM_NUMBER})
 same => n,Set(PJSIP_HEADER(add,X-GSM-To)=${EXTEN})
 same => n,Dial(PJSIP/1001,60)
 same => n,Hangup()
```

The ARI equivalent passes the same pair as channel variables when originating:

```text
PJSIP_HEADER(add,X-GSM-From)=+4915112345678
PJSIP_HEADER(add,X-GSM-To)=+4917098765432
```

On Asterisk 22.x prefer a pre-dial handler over plain `Set` before `Dial`:
header inheritance from calling to callee channel got stricter
(`PJSIP_INHERITABLE_HEADER` exists for a reason), and the handler runs on the
callee channel itself, so nothing is inherited at all:

```ini
exten => _X.,1,NoOp(Outbound via GSM gateway: ${EXTEN})
 same => n,Set(DEST=${EXTEN})
 same => n,Dial(PJSIP/1001,60,b(add-gw-headers^s^1))
 same => n,Hangup()

[add-gw-headers]
exten => s,1,Set(PJSIP_HEADER(add,X-GSM-From)=${SIM_NUMBER})
 same => n,Set(PJSIP_HEADER(add,X-GSM-To)=${DEST})
 same => n,Return()
```

Allow enough time in `Dial()` for GSM setup — 60s is comfortable, 20s is not.
Dialplan and ARI origination are interchangeable here; the gateway sees the
same INVITE either way.

## Addressing and identity

- **Inbound number** — one field per SIM. The R-URI user and `X-GSM-To` are the
  same strict `+E.164` value, so the server maps that number to an assistant.
  The platform-published number is used when available; the field is the
  fallback for carriers that publish none. A wrong configured value therefore
  cannot misroute inbound calls while the SIM reports its real number. The field
  is keyed by SIM slot. On a multi-SIM device the `X-GSM-To`/R-URI pair is what
  selects routing, so no separate addressing settings are needed.
- **From** — `<sip:SIP_USER@server-domain>` on INVITEs and outbound MESSAGEs
  (SMS and delivery reports); REGISTER keeps
  `From: <sip:username@publicIp>`. There is no custom From user or domain.
- **P-Asserted-Identity** — not sent.
- **Registration announcement** — sent to the SIP username.
- **Ring timers** — fixed at 30 s for the first `180` and 70 s maximum ring
  time.

Outbound traffic is matched to a SIM by its source number: the platform-published
MSISDN or the configured value, whichever the server or the device supplies. A
source number that matches neither is refused (calls with `503`, SMS with `400`)
rather than guessed.

`X-GW-Id` in the registration announcement is a per-install UUID. It survives
restarts but changes on uninstall/reinstall or an app-data clear; a server that
keys gateways by id sees a reinstall as a new gateway.

### Transport and media notes

- Numbers are strict E.164: `+` followed by 8–15 digits.
- SRTP is SDES-keyed and offered only over TLS. Over plain UDP the keys would be
  readable on the path, so SRTP stays off there by design.
- Registration uses `Contact: ...;expires=600` and refreshes every 60 s. The NAT
  keepalive is a bare CRLF; OPTIONS is answered, not sent.
- An initial INVITE without `m=audio` is refused with `488`; an in-dialog
  re-INVITE without SDP is still answered with our offer.

### Linux daemon differences

The `linux/` daemon is not kept in parity with this change set:
`linux/src/sipmsg.c` still sends `expires=3600`, `linux/src/rtp.c` implements
PCMU, and the daemon uses a CRLF keepalive. Do not assume the APK and daemon
have the same codec or registration behavior.

## Call status codes

What the gateway answers with is a property of the gateway, not of any one
server, so this holds whichever server you point it at. It reports progress
and failure the way a provider does — on Asterisk that means the dialplan can
branch on `${DIALSTATUS}` and `${HANGUPCAUSE}` instead of guessing.

### Outbound — the server asks the gateway to dial

| Situation | Response |
| --- | --- |
| INVITE received | `100 Trying` |
| Dialling the SIM | `180 Ringing` |
| The mobile answered | `200 OK`, then RTP |
| Callee busy | `486 Busy Here` |
| Callee declined | `603 Decline` |
| No answer, or unreachable | `480 Temporarily Unavailable` |
| Cancelled at the handset | `487 Request Terminated` |
| Number barred | `403 Forbidden` |
| Gateway already on a call | `486 Busy Here` |
| No destination in the INVITE | `488 Not Acceptable Here` |
| Anything failing after the answer | `BYE` |

The `180` carries no SDP, deliberately. Without an SDP answer the server
cannot open an early-media path, so an agent cannot be bridged into a call the
mobile has not picked up yet — if you ever hear the agent start talking before
you answer, something other than this gateway put it there. `183 Session
Progress` is never sent for that reason.

A `488` means the INVITE did not contain both mandatory GSM routing headers,
or `X-GSM-From` did not resolve to an active SIM.

Only a call the gateway answered is ended with `BYE`. One that never connected
is turned down with the final response above, which is the only place the
server learns why the GSM leg did not come up — a `BYE` for an unanswered
INVITE is not valid, and a server that gets one replies `481` and then sits
out its own timer, which makes every failure look alike and look like a
timeout.

### Inbound — the SIM rings and the gateway calls the server

Here the gateway is the caller, so these are the responses it acts on. It
places the INVITE while the GSM leg is still ringing and answers the GSM call
only once the server sends `200 OK`, so the caller hears normal ringing until
the agent is actually on the line, with no dead air at the join.

| Server sends | Gateway does |
| --- | --- |
| `100` / `180` / `183` | Keeps the GSM leg ringing |
| `200 OK` | Answers the GSM call and starts the bridge |
| `486` / `603` / any 4xx-6xx | Ends the GSM call |
| No response | Retries, then gives up and ends the GSM call |

## SMS over SIP

Messages travel as page-mode SIP MESSAGE (RFC 3428) over the registration that
is already up for calls — no second connection, no extra port, nothing for the
server to reach through the NAT.

The gateway does **not** take the default-SMS-app role. Receiving works through
`SMS_RECEIVED`, which reaches any app holding `RECEIVE_SMS`, and sending needs
only `SEND_SMS`; the role exists to *store* messages, which a gateway has no
reason to do. Both permissions are granted by the Magisk module, and the app
re-grants them over root at bring-up if they are missing.

### Received SMS → server

One MESSAGE per message, already reassembled from its parts:

```
MESSAGE sip:1001@example.com SIP/2.0
From: <sip:1001@example.com>;tag=gw123456789
To: <sip:+4915112345678@example.com>
X-SMS-Id: 550e8400-e29b-41d4-a716-446655440000
X-SMS-From: +4917098765432
X-SMS-To: +4915112345678
X-SMS-Received: 2026-09-08T16:20:31Z
X-SMS-Parts: 1
Content-Type: text/plain;charset=UTF-8

Hello from a mobile
```

The Request-URI addresses the registered SIP account (`1001`); `X-SMS-From`
and `X-SMS-To` are the authoritative routing pair. `X-SMS-Id` is the idempotency key: answer
`200` or `202` and the message is done, answer anything else — or nothing — and
the same id is retried every 30s until it lands. A message that arrives while
SIP is down is written to disk and sent when registration returns.

### Server → SMS

```
MESSAGE sip:1001@example.com SIP/2.0
X-SMS-Id: 0ca1c8ad-27e1-4c9e-b6b4-41abca9805d3
X-SMS-From: +4915112345678
X-SMS-To: +4917098765432
Content-Type: text/plain;charset=UTF-8

Reply from the agent
```

`X-SMS-From` and `X-SMS-To` are both mandatory. `X-SMS-From` is the SIM number
that must send the message and must resolve to exactly one active SIM;
`X-SMS-To` is the human recipient. The Request-URI only addresses the SIP
account and is never used as a substitute for either header. Device-local
subscription IDs and SIM slots are intentionally not exposed on the wire.

The response says what the message will cost before you commit to the text:

```
SIP/2.0 202 Accepted
X-SMS-Parts: 1
X-SMS-Encoding: GSM7
```

**Only `202` is a promise.** `400` missing `X-SMS-From`/`X-SMS-To`, an unknown
source SIM, or an empty body; `415` body is not
`text/plain`, `503` `SEND_SMS` not granted (retry later), `405` SMS handling
unavailable — none of those queued anything. A repeat carrying an id already
held is answered `202` and not sent again.

One character outside GSM-7 forces the whole message to UCS-2, which cuts a
part from 160 characters to 70: an 88-character reply is one part in plain
ASCII and two with a single em dash in it. `X-SMS-Encoding` is how a sender
finds that out in time to do something about it.

### Delivery reports

Two reports come back as SIP MESSAGE requests addressed to the registered
account (`1001`). `X-SMS-Event` tells reports apart from inbound SMS, while
`X-SMS-From` and `X-SMS-To` retain the original source-SIM and human-recipient
routing pair.

```
X-SMS-Id: 0ca1c8ad-27e1-4c9e-b6b4-41abca9805d3
X-SMS-Event: submitted
X-SMS-From: +4915112345678
X-SMS-To: +4917098765432
X-SMS-Parts: 1
X-SMS-At: 2026-09-08T16:56:09Z
Content-Type: text/plain;charset=UTF-8

{"id":"0ca1c8ad-…","event":"submitted","to":"+4917098765432","parts":1,
 "sentOk":1,"sentFailed":0,"deliveredOk":0,"deliveredFailed":0,
 "at":"2026-09-08T16:56:09Z"}
```

| `X-SMS-Event` | meaning | more follows? |
|---|---|---|
| `submitted` | the network accepted it | yes — a delivery result |
| `failed` | the network refused it; see `X-SMS-Reason` | no, terminal |
| `delivered` | the SMSC confirmed it reached the handset | no, terminal |
| `undelivered` | the SMSC reported permanent failure | no, terminal |

`X-SMS-Reason` names the failure rather than numbering it — `no_service`,
`radio_off`, `limit_exceeded`, or the RIL code paired with the network's own
cause, e.g. `modem_err/facility_rejected` when the carrier refuses the
submission. `X-SMS-Status` carries the SMSC's status value, or `unknown` when
the report arrived without a readable PDU, so an inferred result never looks
like a stated one.

A report also carries `X-SMS-Smsc` (the handling service centre, from the
delivery-report PDU) and `X-SMS-Encoding` (`GSM7`, `UCS2`, `8BIT`) — both only
known once the message has gone out, so omitted when unknown. `X-SMS-At` is when
the report was produced, not when the message was sent.

A re-sent inbound message carries `X-SMS-Attempt`, counting from 2. It means the
gateway never saw the response last time; the `X-SMS-Id` is unchanged, so it is
the same message.

Reports are retried like anything else: answer `200`/`202`, or the gateway
sends them again, including after the next registration.

### Asterisk (chan_pjsip)

Everything below is chan_pjsip / res_pjsip. Three properties of that driver
govern the whole SMS path and are worth stating once, because each one is a
mistake if assumed otherwise:

- Out-of-call MESSAGEs are enabled per **endpoint** with `message_context`.
  That is the only switch; nothing is needed in a general section, and inbound
  MESSAGE uses the same account the calls register with.
- The channel's **exten is the Request-URI's user part**.
  `rx_data_to_ast_msg` in res_pjsip_messaging.c copies it out of the R-URI, so
  a MESSAGE addressed to `sip:1001@example.com` lands on exten `1001` in the
  message context — not on a literal `s`.

```ini
; pjsip.conf — on the endpoint the gateway registers as.
; One message context per device — copy the block for each new gateway.
[1001]
type=endpoint
...
message_context=sms-from-gsm-1001
identify_by=username
```

The `From` user must equal the endpoint id: a request whose `From` user is not
a provisioned endpoint is rejected with `No matching endpoint found` even
though registration succeeds. `identify_by=username,ip` accepts either during
a mixed-version rollout.

#### Receiving: SMS, reports and gateway announcements

Everything arrives at the registered account, so one context handles it. The
mandatory `X-SMS-From`/`X-SMS-To` pair carries SMS routing, `X-SMS-Event`
separates an inbound message from a report on something we sent, and
`X-GW-Event` marks a gateway lifecycle announcement — which is not an SMS and
must not be handled as one.

Note `${MESSAGE(body)}` for the text; the `X-SMS-*` and `X-GW-*` values are SIP
headers, so they are read with `PJSIP_HEADER(read,...)` — but only on a real
PJSIP channel. An inbound MESSAGE runs on a `Message/ast_msg_queue` channel,
where every `PJSIP_HEADER()` read fails with `This function requires a PJSIP
channel`. So a server that consumes messages over ARI (`TextMessageReceived`
carries the headers as variables) keeps the dialplan as an ack sink only:
match the exten and `Hangup()`, which answers `200` and stops the gateway's
30s retry. The example below is for a server that handles SMS in the dialplan
itself (e.g. via AGI); an ARI consumer must not copy the `PJSIP_HEADER` lines.

```ini
; extensions.conf — exten is the registered account user (1001).
; Pick ONE of the two forms below, not both.
;
; Form A — ack sink with an ARI consumer: the consumer reads SMS, reports and
; announcements from TextMessageReceived, so the dialplan only acks. Two
; lines; adding PJSIP_HEADER() here only produces "requires a PJSIP channel"
; errors. One message context per device — copy the block for each gateway.
[sms-from-gsm-1001]
exten => _X.,1,NoOp(Incoming MESSAGE on exten ${EXTEN})
 same => n,Hangup()

; Form B — dialplan-native handler (e.g. via AGI): read and route here.
; Only for servers with no ARI consumer; never combine with Form A.
;[sms-from-gsm-1001]
;exten => _X.,1,NoOp(MESSAGE ${MESSAGE(from)} -> ${MESSAGE(to)})
; same => n,Set(GW_EVENT=${PJSIP_HEADER(read,X-GW-Event)})
; same => n,GotoIf($["${GW_EVENT}" != ""]?gateway,sms)
;
;; A registration announcement: device identity, audio profile, own numbers.
;; Not an SMS — hand it to whatever tracks devices, or just log it.
; same => n(gateway),NoOp(GW ${GW_EVENT} id=${PJSIP_HEADER(read,X-GW-Id)} profile=${PJSIP_HEADER(read,X-GW-Profile)} numbers=${PJSIP_HEADER(read,X-GW-Numbers)})
; same => n,Hangup()
;
;; A received SMS. X-SMS-From is the human sender and X-SMS-To is the
;; receiving SIM. MESSAGE(body) is the reassembled text.
; same => n(sms),Set(ID=${PJSIP_HEADER(read,X-SMS-Id)})
; same => n,Set(EVENT=${PJSIP_HEADER(read,X-SMS-Event)})
; same => n,Set(FROM=${PJSIP_HEADER(read,X-SMS-From)})
; same => n,Set(TO=${PJSIP_HEADER(read,X-SMS-To)})
; same => n,NoOp(SMS id=${ID} event=${EVENT} From=${FROM} To=${TO})
; same => n,Hangup()
```

`submitted` is not the end of the story — a `delivered` or `undelivered`
follows it — so a handler that closes the message out on the first report
closes it too early. `failed` and `delivered`/`undelivered` are terminal.

#### Content-Type

An out-of-call MESSAGE must be `text/plain`. `check_content_type()` in
res_pjsip_messaging.c accepts only that and answers `415` for anything else,
so an `application/json` body is refused outright. (`check_content_type_in_dialog`
is laxer and takes `text/*` and `application/*`, but that is the in-dialog
path and does not apply to an out-of-call MESSAGE.) Put the JSON in the body
with `text/plain` and mirror every field into a header — which is what the
gateway does for both SMS and announcements, and what makes `PJSIP_HEADER()`
sufficient without parsing anything.

#### Sending

Two equal paths. Over ARI (`PUT /endpoints/{tech}/{resource}/sendMessage`),
`?from=` names the endpoint that owns the sending SIM. From the dialplan,
`MessageSend()` with `MESSAGE_DATA()` headers (`Gosub(sms-out,s,1(recipient,text))`).
The Request-URI carries the account name and both routing values travel as
mandatory headers: `X-SMS-From` selects the sending SIM and `X-SMS-To` names
the human recipient.

From the dialplan, `MessageSend()` with `MESSAGE_DATA()` headers does the same
job (`Gosub(sms-out,s,1(recipient,text))`). The gateway ignores the
Request-URI user and routes purely on the two headers, so the `To:` below is
ceremonial:

```ini
[sms-out]
exten => s,1,NoOp(SMS to ${ARG1})
 same => n,Set(MESSAGE(body)=${ARG2})
 same => n,Set(MESSAGE_DATA(X-SMS-From)=${SIM_NUMBER})
 same => n,Set(MESSAGE_DATA(X-SMS-To)=${ARG1})
; Stable id for retries, so the gateway dedupes the request and the delivery
; reports match back to this send. Omit it and the gateway mints one, which
; arrives only in the reports.
 same => n,Set(MESSAGE_DATA(X-SMS-Id)=${UNIQUEID})
 same => n,MessageSend(PJSIP/1001,sip:agent@example.com)
 same => n,NoOp(send status: ${MESSAGE_SEND_STATUS})
 same => n,Return()
```

`MESSAGE_SEND_STATUS` is `SUCCESS` for the `202`, which means the gateway has
the message queued — not that it reached anyone. `Content-Type` defaults to
`text/plain`; anything else gets a `415`.

Nothing above is dialplan-only — AMI's `MessageSend` action and ARI's
`PUT /endpoints/{tech}/{resource}/sendMessage` take the same body and variables.

#### SMS delivery notes

The gateway requires both strict E.164 routing headers:

```text
X-SMS-From
X-SMS-To
```

`X-SMS-From` must resolve to exactly one active SIM. Device-local subscription
IDs and SIM slots are not wire fields and are never used as fallbacks. The SIP
account in the Request-URI only addresses the registered peer.

Carriers also rate-limit SMS independently of anything here: a run of sends can
end in `modem_err/facility_rejected` for every destination, including the SIM's
own number, until the allowance resets.

## Architecture

```
┌─────────────────┐     GSM      ┌──────────────────┐
│  Remote Caller   │◄───────────►│  Android Phone    │
│  (local #)       │   voice     │  (Redmi + SIM)    │
└─────────────────┘              │                    │
                                 │  ┌──────────────┐ │
                                 │  │ InCallService │ │  GSM call control
                                 │  └──────┬───────┘ │
                                 │         │         │
                                 │  ┌──────▼───────┐ │
                                 │  │ Orchestrator  │ │  Bridges GSM ↔ SIP
                                 │  └──────┬───────┘ │
                                 │         │         │
                                 │  ┌──────▼───────┐ │
                                 │  │  SIP Client   │ │  Registration + calls
                                 │  │  RTP Session  │ │  G.722 audio stream
                                 │  └──────┬───────┘ │
                                 └─────────┼─────────┘
                                           │ SIP/RTP
                                           │ (WiFi)
                                 ┌─────────▼─────────┐
                                 │    SIP Server      │
                                 │  (Asterisk, etc.)  │
                                 └─────────┬─────────┘
                                           │
                                 ┌─────────▼─────────┐
                                 │ Agent / queue /   │
                                 │ extension         │
                                 └───────────────────┘
```

## Magisk Module

The `gsm2sip-magisk.zip` module carries the APK and prepares the device for it:

1. **Installs the app as a privileged system app** (`system/priv-app/GSM2SIP`)
   and grants it the telephony privileges it needs
   (`privapp-permissions-gsm2sip.xml`):
   - `CAPTURE_AUDIO_OUTPUT` — capture audio from other sources
   - `MODIFY_PHONE_STATE` — control telephony
   - `READ_PRIVILEGED_PHONE_STATE` — detailed call state info
   - `CALL_PRIVILEGED` — place the outbound GSM leg

2. **Lifts Android's audio concurrency limits** (`system.prop`), so a call can
   be captured and agent audio injected at the same time:
   - `voice.voip.conc.disabled=false` — VoIP audio during GSM calls
   - `voice.record.conc.disabled=false` — audio recording during calls
   - `voice.playback.conc.disabled=false` — audio playback during calls

3. **Hides PermissionController** (`.replace` overlay). It otherwise sets the
   `RECORD_AUDIO` app op to `MODE_FOREGROUND`, which denies `AudioRecord` to a
   foreground service started at boot with no Activity in the foreground —
   silently, with `AudioRecord` returning zeros. See Troubleshooting.

4. **Prepares the runtime environment** on boot: grants the 11 runtime
   permissions, seeds the Magisk superuser policy to allow so a headless
   gateway never stalls on a prompt nobody is there to answer, lifts the
   outgoing-SMS rate limit, and silences the default SMS app's notifications.

5. **Deploys `tinymix`** matching the device ABI — see the ABI note under
   [Build](#build).

Reboot to activate.

## Troubleshooting

- **Agent hears silence**: the foreground service must be started while an
  Activity is visible. Android 12+ withholds `PROCESS_CAPABILITY_FOREGROUND_MICROPHONE`
  from a service started in the background, and AudioPolicy then feeds
  `AudioRecord` zeros without any error (`rec update ... silenced` in
  `dumpsys audio`). The module launches the UI on boot for this reason.
- **Agent hears itself / heavy noise**: capture must use `VOICE_DOWNLINK`, not
  `VOICE_CALL`. The latter mixes uplink and downlink, and the uplink carries
  the injected agent audio.
- **Caller hears the room or their own echo**: the phone's mic is in the GSM
  uplink. Muting it only works through `AudioManager` — the ALSA voice mutes
  are rewritten by the HAL, and they are 3-element arrays
  (`{mute, session_vsid, ramp_ms}`), so a single-value `tinymix` write silently
  does nothing.
- **Calls loop back and never answer**: the Own Number setting is unset, so the
  gateway is INVITEing its own extension.
- **One-way audio**: Ensure the Magisk module is installed and device is rebooted
- **Echo**: On the digital path there is no acoustic echo to cancel — capture
  reads the modem downlink, not the microphone. If you are hearing echo, the
  device is running the acoustic fallback, so check which `DeviceProfile` was
  selected (logged as `Selected profile:` on start-up). Note that playback uses
  `USAGE_MEDIA`, not `USAGE_VOICE_COMMUNICATION`: the latter does not reach the
  modem uplink on Qualcomm.
- **SIP not registering**: Check WiFi connectivity, server address, and credentials
- **Calls not auto-answering**: Ensure the app is set as the default phone app
- **Audio drops**: Check WiFi stability; the app holds a WiFi lock but poor signal will cause issues
