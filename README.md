# TrashTime 垃圾車

An Android app that shows when the garbage truck comes to your street in Taiwan, on a 3D map, and reminds you before it arrives.

看 3D 地圖就知道垃圾車幾點到你家，到之前還會提醒你。全台灣 22 個縣市都能查。

## Download

1. On your Android phone, open the [latest release](https://github.com/porhuat/TrashTime/releases/latest).
2. Download the `.apk` file and open it.
3. If Android asks, allow your browser to install apps.

Free for personal use. Please download it only from this page.

### 下載

1. 用 Android 手機打開[最新版本](https://github.com/porhuat/TrashTime/releases/latest)。
2. 下載 `.apk` 檔，點開安裝。
3. 如果手機詢問，允許瀏覽器安裝應用程式。

個人使用免費，請只從這個頁面下載。

## Features

- About 148,000 stops in all 22 cities and counties
- What each stop takes on each day: garbage, food scraps, recycling
- A reminder 0 to 60 minutes before the truck comes
- A 3D map with real streets that turns dark after sunset
- Live trucks in New Taipei, Taichung, Tainan and Kaohsiung. In other places, trucks move by the timetable
- **What goes where?**: search about 290 things to see how to sort them (paper, plastic, glass, metal and more), and the next day your stop takes them
- The phone number of the environment office of each city, to book a pickup of big things
- The nearest bin for old clothes, for now only in Taipei
- **Take me there**: the map follows you, turns with your phone and shows the way on foot
- The timetable updates by itself, and you get a message when a stop you saved gets a new time
- A Home screen widget
- English and Chinese
- No account. Your stops and your position stay on your phone

## Good to know

- The app looks for a newer timetable on GitHub about once a day, and [a weekly job](.github/workflows/timetable.yml) makes it from open data. Changhua, Nantou, Pingtung and Taitung stay as they were in December 2026, because the open data leaves out too many of their stops.
- Changes on national holidays are not included, and trucks can be late. Check with your local cleaning team when it matters.
- The rules for sorting are from December 2026. They differ between cities, and the list knows only the main differences. The crew of the truck has the last word.
- Some stops have no position in the data. The app looks up the address, so the place on the map can be wrong.
- The map and the live trucks need the internet. The timetable and the reminders do not.
- The way on foot uses the streets on the map. It can miss a closed path or a crossing, so look around when you walk.
- The map comes from OpenFreeMap. Address search uses the geocoder of your phone, which is usually Google's.

## Requirements

Android 12 (API 31) or later

## Build

You need this only if you want to read or change the code.

1. Clone this repository and open it in Android Studio.
2. Wait for the Gradle sync to finish.
3. Connect a phone with USB debugging on, and press Run.

## Code

| File | What it does |
| --- | --- |
| `MainActivity.kt` | The screens (Jetpack Compose) |
| `TruckMap.kt` | Talks to the 3D map |
| `assets/map/` | The map page (MapLibre GL JS and three.js) |
| `Stop.kt` | A stop, and the dates its truck comes |
| `StopStore.kt` | Reads the timetable and saves your choices |
| `Items.kt` | The list of things and where they go |
| `Timetable.kt` | Gets newer timetables and tells you what changed |
| `Follow.kt` | Finds your saved stops again in a new timetable |
| `Reminders.kt` | Alarms and notifications |
| `LiveTrucks.kt` | Reads where the trucks are now |
| `WhatsNew.kt` | The page with what is new, from `assets/changes.txt` |
| `tools/update.py` | Makes the timetables on GitHub |
| `Me.kt` | Your position and the way you face |
| `Places.kt` | Finds the position of an address |
| `Night.kt` | Sunrise and sunset |
| `TrashWidget.kt` | The Home screen widget |

## Data

Timetables from the Ministry of Environment (環境部環境管理署) and the city governments. Map data (c) OpenStreetMap contributors. See [THIRD_PARTY.md](THIRD_PARTY.md) for all sources and their terms.

## License

Copyright (c) 2026 PorHuat (吳部發). All rights reserved.

You may read the code, and build or download the app for your own personal use. You may **not** sell it, publish it on Google Play or any other app store, or use it in a commercial product without written permission. See [LICENSE](LICENSE).

個人使用免費。未經書面同意，不得販售、上架到 Google Play 或任何商店，也不得用於商業用途。

Not affiliated with any government office.
