# Soovee TV Enigma

**Your Enigma2 receiver as a real TV app on Android TV and Google TV.**
Live channels, a full guide with descriptions, radios and HbbTV, all with a plain remote. No cloud, no account, no ads.

[Česky](#česky) · [Build it](#build-it) · [What it does not do](#what-it-does-not-do)

![Channels with the picture still playing](docs/kanaly.png)

Most Enigma2 apps are remotes for your phone. This one is for the sofa: the receiver stays by the aerial, the big screen
is anywhere on your network, and it feels like an ordinary television.

## What it does

- **The picture never stops.** Look through channels or the guide and what you watch plays on in a small window.
- **A guide worth reading.** Whole descriptions, length, genre and subtitles, and what comes next.
- **Channels in your order.** Pick one up, carry it, put it down. Your receiver's own lists are not touched.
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

## Build it

You need JDK 17 and the Android SDK 34.

```sh
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

It is signed with your own debug key. On the first start type the receiver's address or let the app look for it.

**Station logos** are trade marks and are not here. The app takes them from your receiver when it has picons; otherwise it
draws a coloured tile with the name, or uses pictures you put in `app/src/main/assets/logos`.

## What it does not do

It has no channels of its own, no playlists and no links to streams: it plays only what your receiver gets. It does not
get around encryption. It does not record and does not change the receiver's settings.

## Your privacy

The app talks to your receiver and, for HbbTV, to the station's own pages. Nothing else, and no
statistics of ours. The receiver's password is not stored.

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
- **Kanály podle sebe.** Kanál vezmeš, přeneseš a položíš. Seznamy v přijímači zůstanou, jak jsou.
- **HbbTV s červeným tlačítkem**, i z ovladače bez barevných tlačítek.
- **Popis pro nevidomé** přimíchaný do hlavního zvuku.
- **Kanály v rozlišení 540p dopočítané na Full HD**, s porovnáním vedle sebe. Ve výchozím stavu vypnuté.
- **Rádia** s vlastní obrazovkou a programem.
- **Ohleduplnost k přijímači.** Nepřeladí ho, když nahrává nebo vysílá jinam, a napřed se zeptá.

**Co potřebuješ:** přijímač s Enigma2 a OpenWebif ve stejné síti a televizi, box nebo projektor s Androidem 8 a novějším.

**Stav:** raná verze, zatím vyzkoušená s jedním přijímačem a jedním projektorem na českém DVB-T2. Máš jiný? [Napiš, jak to
dopadlo](../../issues), to pomůže nejvíc.

**Co nedělá:** nemá vlastní kanály, seznamy ani odkazy na vysílání, přehraje jen to, co chytí tvůj přijímač. Neobchází
šifrování, nenahrává a nemění nastavení přijímače. Loga stanic tu nejsou, vezmou se z přijímače, pokud je má.
