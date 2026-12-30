# Soovee TV Enigma

**Your Enigma2 receiver as a real TV app on Android TV and Google TV.**
Live channels, a full guide with descriptions, radios and HbbTV, all with a plain remote. No cloud, no account, no ads.

[Česky](#česky) · [Install it](#install-it) · [Build it](#build-it) · [What it does not do](#what-it-does-not-do)

![Channels with the picture still playing](docs/kanaly.png)

Most Enigma2 apps are remotes for your phone. This one is for the sofa: the receiver stays by the aerial, the big screen
is anywhere on your network, and it feels like an ordinary television.

## What it does

- **The picture never stops.** Look through channels or the guide and what you watch plays on in a small window.
- **A guide worth reading.** Whole descriptions, length, genre and subtitles, and what comes next.
- **Channels in your order.** Hold OK to pick one up, carry it with the arrows, put it down. Or sort by multiplex or name. Your receiver's own lists are not touched.
- **IPTV next to the other channels.** Add your own playlist by address or from a file: M3U, M3U8, XSPF, PLS, ASX, JSON,
  Enigma2 bouquets or plain text, also packed as gz, xz or zip. From a long one you pick only the groups you want.
- **A guide in XMLTV** from an address or a file: `.xml`, `.xml.gz`, `.xz`, `.zip`. It fills what the broadcast lacks.
- **HbbTV with the red button**, also from remotes without coloured keys. *(Czech stations so far.)*
- **Audio description mixed over the main sound**, which most players cannot do with a DVB track.
- **Small 540p channels enlarged to Full HD** on the graphics chip, with a side by side comparison. Off by default.
- **Radios** with their own screen and programme.
- **Polite to the receiver.** It never retunes a box that records or streams to somebody else, and asks first.

| | |
|---|---|
| ![Guide](docs/program.png) | ![About the programme](docs/o-poradu.png) |
| ![Radio](docs/radio.png) | ![Ordering channels](docs/srovnat.png) |

*The pictures are drawn by the app's own code with made-up programmes.*

## What you need

- An Enigma2 receiver with **OpenWebif** (OpenATV and similar images) on the same network.
- A TV, box or projector with **Android 8 or newer** that can decode what your channels send (often HEVC).

State: **early version**. So far tried with one receiver on OpenATV and one Google TV projector, on Czech DVB-T2. If yours
is another, [tell us how it went](../../issues): that helps the most. The app speaks Czech for now; translations are welcome.

## Install it

1. Download the `.apk` from [Releases](../../releases). Nothing there yet? The first one is being tried; until then [build it](#build-it). It is signed by SooveeApp; the certificate's SHA-256 is
   `65526ea333f036f5975ab14fdc540c255c1206875b03ecb83872728105a7ffcf`.
2. Get it to the TV: from a USB stick with a file manager, or `adb install Soovee-TV-Enigma-0.3.9.apk`. Android asks once
   whether that app may install others.
3. On the first start type the receiver's address or let the app look for it.

There are no automatic updates: a new version is installed over the old one and keeps your settings.

## Build it

You need JDK 17 and the Android SDK 34.

```sh
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

It is signed with your own debug key, or with yours from `-PsooveeKeyProperties=<file>`. Such a build cannot be installed
over one from Releases; remove that first.

**Station logos** are trade marks and are not here. The app takes them from your receiver when it has picons; otherwise it
draws a coloured tile with the name, or uses pictures you put in `app/src/main/assets/logos`. In Settings → Loga stanic
you can also ask for one set of the same look, for Czech television and radio. It then comes straight from two public
collections kept by volunteers, [tv-logos](https://github.com/tv-logo/tv-logos) and [picons](https://github.com/picons/picons) (GPL-3.0).
Nothing is downloaded until you ask.

## What it does not do

**IPTV and XMLTV**: no playlist and no address comes with the app, you add your own in Settings. Please add only what you
may watch. Not supported: `bz2` files, `rtmp` and `rtp` streams. Reading the formats is covered by tests; playing has not
been tried on many services yet.

It has no channels of its own and comes with no playlist and no links to streams: it plays what your receiver gets and
what you add, and opens the stations' own HbbTV pages. It does not get around encryption. It does not record and does not change the receiver's settings.

## Your privacy

The app talks to your receiver and, for HbbTV, to the station's own pages; to GitHub for the logos, only if you ask for
them; and to the addresses of playlists and guides you enter, which stay in the app's own storage on your device. Nothing else, and no statistics of ours. The receiver's password is not stored.

## Help

Ideas, fixes and reports are welcome, see [CONTRIBUTING](CONTRIBUTING.md). A tuner right in your TV? Try its sister,
[Soovee TV](https://github.com/SooveeApp/soovee-tv). If you like the app, a star helps others find it.

Licence: [Apache 2.0](LICENSE). Parts made by others: [THIRD-PARTY](THIRD-PARTY.md).

---

## Česky

**Přijímač s Enigma2 jako opravdová televizní aplikace pro Android TV a Google TV.**
Živé vysílání, program s popisy, rádia a HbbTV, všechno obyčejným ovladačem. Bez cloudu, bez účtu a bez reklam.

Většina aplikací pro Enigma2 je ovladač do mobilu. Tahle je do obýváku: přijímač zůstane u antény, velká obrazovka může
být kdekoli v domácí síti a chová se jako běžná televize.

- **Obraz se nezastaví.** Listuješ kanály nebo programem a pořad hraje dál v malém okně.
- **Program, který se dá číst.** Celý popis, délka, žánr, titulky a co bude potom.
- **Kanály podle sebe.** Podržením OK kanál vezmeš, šipkami přeneseš a položíš. Jde řadit i podle multiplexu nebo abecedy. Seznamy v přijímači zůstanou, jak jsou.
- **IPTV vedle ostatních kanálů.** Vlastní playlist z adresy nebo souboru: M3U, M3U8, XSPF, PLS, ASX, JSON, bouquet
  z Enigma2 i prostý text, také v gz, xz nebo zip. Z dlouhého vybereš jen skupiny, které chceš.
- **Program z XMLTV** z adresy nebo souboru: `.xml`, `.xml.gz`, `.xz`, `.zip`. Doplní, co ve vysílání chybí.
- **HbbTV s červeným tlačítkem**, i z ovladače bez barevných tlačítek.
- **Popis pro nevidomé** přimíchaný do hlavního zvuku.
- **Kanály v rozlišení 540p dopočítané na Full HD**, s porovnáním vedle sebe. Ve výchozím stavu vypnuté.
- **Rádia** s vlastní obrazovkou a programem.
- **Ohleduplnost k přijímači.** Nepřeladí ho, když nahrává nebo vysílá jinam, a napřed se zeptá.

**Co potřebuješ:** přijímač s Enigma2 a OpenWebif ve stejné síti a televizi, box nebo projektor s Androidem 8 a novějším.

**Stav:** raná verze, zatím vyzkoušená s jedním přijímačem a jedním projektorem na českém DVB-T2. Máš jiný? [Napiš, jak to
dopadlo](../../issues), to pomůže nejvíc.

**Instalace:** (první vydání se ještě zkouší, zatím si aplikaci můžeš sestavit) stáhni `.apk` z [Releases](../../releases), přenes ho do televize třeba na USB a otevři ve správci souborů.
Android se jednou zeptá, jestli smí aplikace instalovat. Po spuštění zadej adresu přijímače, nebo ji nech najít.

**Co nedělá:** nemá vlastní kanály, žádný playlist ani odkazy na vysílání, přehraje to, co chytí tvůj přijímač a co si přidáš, a otevře vlastní HbbTV stránky stanic. Neobchází
šifrování, nenahrává a nemění nastavení přijímače. Loga stanic tu nejsou, vezmou se z přijímače, pokud je má.
V Nastavení → Loga stanic si můžeš vyžádat jednotnou sadu pro televize i rádia. Stáhne se přímo z veřejných sbírek
[tv-logos](https://github.com/tv-logo/tv-logos) a [picons](https://github.com/picons/picons).
