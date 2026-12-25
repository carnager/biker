<p align="center"><img src="docs/icon.png" width="84" alt=""></p>

<h1 align="center">Biker</h1>

<p align="center">
  Offline bike navigation for Android, in English and German.<br>
  <a href="https://carnager.github.io/biker/">Website</a> ·
  <a href="https://apps.mooned.de/biker/biker-2.2-arm64.apk">Download APK (2.2)</a> ·
  <a href="https://apps.mooned.de/">F-Droid repository</a> ·
  <a href="HANDBUCH.md">Handbuch auf Deutsch</a>
</p>

Biker plans bike routes and guides you along them without a connection. Download the area you need once. Search, routing, rerouting and spoken directions then run on the phone.

<p align="center">
  <img src="docs/ride.webp" width="24%" alt="Turn-by-turn directions during a ride">
  <img src="docs/compare.webp" width="24%" alt="A planned route coloured by traffic, with profiles compared">
  <img src="docs/profiles.webp" width="24%" alt="Bike types, profiles and elevation">
  <img src="docs/pois.webp" width="24%" alt="Categories for places along the way">
</p>

## Install

Requires **Android 8 or later**.

- **With updates:** add [the Mooned repository](https://apps.mooned.de/) to your F-Droid client and search for **Biker**.
- **Direct download:** [APK for 64-bit ARM phones](https://apps.mooned.de/biker/biker-2.2-arm64.apk) (11 MB), which fits nearly every current phone.

On first start, download the map around you or any town. Spoken directions need an offline voice for the app's language in Android's text-to-speech settings. Without one, arrows and distances still work.

## What it does

- **Compare routes.** Everyday, Fast, Relaxed and Sporty side by side, with time, climb and share of quiet ways. The line is coloured by traffic, surface or gradient.
- **Fit your bike.** City, e-bike, road, gravel or cargo. Avoid stairs, steep climbs, cobbles or main roads.
- **Round trips.** 5 to 100 km in the direction you choose, calculated on the phone.
- **Ride.** Street names, spoken turns, a speedometer view, automatic night mode and rerouting that takes your direction of travel into account. Add a stop or avoid a closed road on the way.
- **Find things.** Addresses, drinking water, repair stations, bike shops, cafés and more in the downloaded maps.
- **Shape the route.** Drag the line onto another street and save stretches you prefer or avoid.
- **Record and follow.** Record rides, and import, follow and export GPX tracks.

## Privacy

No account, no ads, no tracking. Places, history, recordings and preferences stay on the phone. Biker goes online to download map tiles from [OpenFreeMap](https://openfreemap.org/) and routing data from [BRouter](https://brouter.de/), and those servers see which areas are requested.

## Good to know

Traffic, surface and time are estimates from OpenStreetMap data, not measurements. Maps can be incomplete or out of date, so signs and the road in front of you come first. House numbers marked **≈** are approximate.

## Build and test

Tested with JDK 21, Android SDK 36, build tools 37.0.0, Python 3.11+, [uv](https://docs.astral.sh/uv/), curl and unzip. Set `JAVA_HOME` and `ANDROID_HOME`.

```sh
git clone https://github.com/carnager/biker.git
cd biker
./scripts/prepare     # downloads and prepares map, routing and test data
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Add `-Pphone` for a smaller APK for 64-bit ARM phones only.

**Add a language:** copy `app/src/main/res/values/strings.xml` to a new folder such as `values-fr` and translate it. The build adds the language to the app, and a test reports missing texts.

The [manual](HANDBUCH.md) (in German) explains every feature in detail. [routing/](routing/README.md) contains the route tests.

## Built on

[BRouter](https://github.com/abrensch/brouter) for routing, [MapLibre Native](https://github.com/maplibre/maplibre-native) for the map, map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright) (ODbL), tiles © [OpenMapTiles](https://openmaptiles.org/), [Natural Earth](https://www.naturalearthdata.com/), and [GeoNames](https://www.geonames.org/) (CC BY 4.0).

## Feedback

[Open an issue](https://github.com/carnager/biker/issues) with your Android version and phone model. For route problems, two public points near the spot are enough. Please don't post your home address.
