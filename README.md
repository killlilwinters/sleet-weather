<p align="center">
  <img src="docs/icon.png" width="112" height="112" alt="Sleet Weather app icon" />
</p>

<h1 align="center">Sleet Weather</h1>

<p align="center">
  A pixel-art recreation of the iOS 27 Weather app for Android, with real Liquid Glass.
</p>

<p align="center">
  <a href="https://github.com/killlilwinters/sleet-weather/releases"><img src="https://img.shields.io/badge/Android-13%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 13+" /></a>
  <img src="https://img.shields.io/badge/Kotlin-Compose%20%2B%20AGSL-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin, Jetpack Compose, and AGSL" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-5B8DEF?style=flat-square" alt="MIT License" /></a>
</p>

<p align="center">
  <img src="docs/screenshots/pixel-2_5x.png" width="265" alt="Sunny daytime sky over Tokyo with frosted Liquid Glass cards and dock buttons" />
  <img src="docs/screenshots/hero-storm.png" width="265" alt="Thunderstorm sky with a stepped-leader lightning bolt illuminating the clouds" />
  <img src="docs/screenshots/hero-moon.png" width="265" alt="Real-geography 3D pixelated Moon detail sheet with interactive haptic dial" />
</p>

<p align="center"><sub>Sunny sky, thunderstorm bolt (both previewed via Display Lab), and the 3D pixelated Moon sheet.</sub></p>

---

Sleet Weather draws everything on one virtual pixel grid—clouds, rain, snow, lightning, the 3D Moon, maps, and refractive glass—with stepped edges and 8×8 Bayer dithering instead of smooth gradients. No accounts, no tracking, and no API keys.

## What's Inside

### Liquid Glass

Cards frost a shared blurred copy of the sky while keeping their titles pinned as they scroll under the header. Floating buttons, menus, capsules, switches, and the hourly selector bubble refract the real scene behind them on the pixel grid, bending text and icons at their rims and lighting up towards your finger.

<p align="center">
  <img src="docs/screenshots/glass-selector.gif" width="480" alt="Animation of dragging the Liquid Glass selector bubble across the hourly forecast icons" />
</p>

<p align="center">
  <img src="docs/screenshots/glass-cards.png" width="280" alt="Scrolled forecast cards over Tokyo with Liquid Glass dock buttons refracting the cards behind them" />
</p>

### Bayer-Dithered Sky & Pixel Size

Every sky uses an 8×8 ordered Bayer matrix over curated colour ramps. In **Settings → Pixel Size**, you can pick how fine or chunky the virtual pixel grid is—from **1×** (2 px) to **4×** (8 px), with **2.5×** (5 px) as the default. Speeds, sway, and spacing stay consistent on screen at every scale.

<p align="center">
  <img src="docs/screenshots/pixel-1x.png" width="265" alt="Tokyo weather screen rendered at 1x pixel size (2 screen pixels per cell)" />
  <img src="docs/screenshots/pixel-2_5x.png" width="265" alt="Tokyo weather screen rendered at the default 2.5x pixel size (5 screen pixels per cell)" />
  <img src="docs/screenshots/pixel-4x.png" width="265" alt="Tokyo weather screen rendered at 4x pixel size (8 screen pixels per cell)" />
</p>

<p align="center"><sub>Same screen at <b>1×</b> (2 px), <b>2.5×</b> (5 px, default), and <b>4×</b> (8 px).</sub></p>

### Weather That Moves Between Cities

Swipe across your saved cities and the sky transforms in stages with your finger: precipitation clears, the sun or moon and ambient light shift, clouds gather or thin out, and the next city's rain or snow begins. You can also move a finger along the dots in the dock to run through your cities, with a light tick for each. When a city's weather changes in place, it transitions through the same stages.

**Settings → Immersive Effects → City Landmarks** adds a stylized pixel skyline above every city’s forecast. Cities listed below have hand-drawn landmarks. For other cities, Sleet creates a repeatable illustration of rooftops and towers, not a map of real buildings. Windows light up at dusk, snow settles on roofs once it falls, and distant buildings fade into rain or fog, in step with the sky. On an unfolded phone or a tablet the city runs across all lanes of cards. The artwork is bundled with the app, uses no extra location requests and is off by default.

<details>
<summary>Hand-drawn skylines</summary>

- **Poland** — Białystok, Bydgoszcz, Częstochowa, Gdańsk, Gdynia, Gorzów Wielkopolski, Katowice, Kielce, Kraków, Lublin, Olsztyn, Opole, Poznań, Radom, Rzeszów, Szczecin, Toruń, Warsaw, Wrocław, Zielona Góra, Łódź.
- **Germany** — Berlin, Bochum, Bremen, Cologne, Dortmund, Dresden, Duisburg, Düsseldorf, Essen, Frankfurt am Main, Hamburg, Hanover, Leipzig, Munich, Nuremberg, Stuttgart.
- **France** — Bordeaux, Lille, Lyon, Marseille, Montpellier, Nantes, Nice, Paris, Reims, Rennes, Strasbourg, Toulouse.
- **Ukraine** — Bila Tserkva, Cherkasy, Chernihiv, Chernivtsi, Dnipro, Donetsk, Horlivka, Ivano-Frankivsk, Kamianske, Kharkiv, Kherson, Khmelnytskyi, Kremenchuk, Kropyvnytskyi, Kryvyi Rih, Kyiv, Luhansk, Lutsk, Lviv, Makiivka, Mariupol, Mykolaiv, Odesa, Poltava, Rivne, Sevastopol, Simferopol, Sumy, Ternopil, Uzhhorod, Vinnytsia, Zaporizhzhia, Zhytomyr.
- **United Kingdom** — Belfast, Birmingham, Bristol, Cardiff, Edinburgh, Glasgow, Leeds, Liverpool, London, Manchester, Newcastle upon Tyne, Nottingham, Sheffield.
- **United States** — Atlanta, Baltimore, Boston, Charlotte, Chicago, Dallas, Denver, Detroit, Houston, Los Angeles, Miami, Minneapolis, New York, Orlando, Philadelphia, Phoenix, Portland, Riverside, San Antonio, San Diego, San Francisco, Seattle, St. Louis, Tampa, Washington, DC.
- **Australia** — Adelaide, Brisbane, Canberra, Darwin, Gold Coast, Hobart, Melbourne, Newcastle, Perth, Sunshine Coast, Sydney, Wollongong.
- **Japan** — Chiba, Fukuoka, Hamamatsu, Hiroshima, Kawasaki, Kitakyushu, Kobe, Kumamoto, Kyoto, Nagoya, Niigata, Okayama, Osaka, Sagamihara, Saitama, Sakai, Sapporo, Sendai, Shizuoka, Tokyo, Yokohama.
- **China** — Beijing, Changchun, Chengdu, Chongqing, Dalian, Guangzhou, Hangzhou, Harbin, Hong Kong, Jinan, Macao, Nanjing, Ningbo, Qingdao, Shanghai, Shenyang, Shenzhen, Tianjin, Wuhan, Xiamen, Xi’an.
- **Brazil** — Aracaju, Belo Horizonte, Belém, Boa Vista, Brasília, Campo Grande, Cuiabá, Curitiba, Florianópolis, Fortaleza, Goiânia, João Pessoa, Macapá, Maceió, Manaus, Natal, Palmas, Porto Alegre, Porto Velho, Recife, Rio Branco, Rio de Janeiro, Salvador, São Luís, São Paulo, Teresina, Vitória.
- **South Korea** — Andong, Busan, Changwon, Cheongju, Chuncheon, Daegu, Daejeon, Goyang, Gwangju, Hongseong, Hwaseong, Incheon, Jeju City, Jeonju, Muan, Sejong, Seoul, Suwon, Ulsan, Yongin.
- **Canada** — Calgary, Charlottetown, Edmonton, Fredericton, Halifax, Hamilton, Iqaluit, Kitchener, London (Ontario), Montréal, Oshawa, Ottawa, Québec City, Regina, Saskatoon, St. Catharines, St. John’s, Toronto, Vancouver, Victoria, Whitehorse, Windsor, Winnipeg, Yellowknife.
- **Other cities** — Reykjavík, Varna.

City center coordinates adapted from [GeoNames](https://www.geonames.org/) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

</details>

The city list is just as alive: every card shows that city's own sky, with drifting clouds, twinkling stars, falling rain and snow, and flashes of lightning.

The stars are real. At night you see the constellations that stand over the city at that moment, in the app and in the widgets: Orion on a winter evening in Los Angeles, the same Orion upside down in Sydney, and the Southern Cross from Singapore in May. They turn through the night and change with the seasons. Look for them yourself: Sleet draws no lines and no names.

In the city list, swipe a card to the left to delete that city, or choose **Edit List** from the `•••` menu to reorder your cities. The cards and their controls move as one.

<p align="center">
  <img src="docs/screenshots/pixel-2_5x.png" width="265" alt="Clear daytime sky with sunlit clouds" />
  <img src="docs/screenshots/city-sunset.png" width="265" alt="Warm sunset sky with low sun and dithered cloud bands" />
  <img src="docs/screenshots/city-night.png" width="265" alt="Clear night sky with dithered stars and moon" />
</p>

<p align="center"><sub>Day, sunset, and clear night skies rendered on the same shader (weather states previewed via Display Lab).</sub></p>

### Foldables & Tablets

Sleet lays itself out for the window it is in. Unfolded, the cards stand in two lanes under a wide sky, details open in a sheet in the middle, and your cities slide in as a sidebar with their living skies. On a phone that is folded across, the buttons move beside the cards to leave the short screen to the weather. Fold or unfold while you read, and the same card, sheet, map, or search is still in front of you. One arrangement of the cards serves both screens.

### Storms & Cloud-Scattered Lightning

Thunderstorms mostly flash inside the clouds, with roughly one in five strikes breaking out as a bolt. Each bolt grows downward as a branching stepped leader before the bright return stroke races back up the channel, lighting surrounding cloud layers and nearby glass along with a brief thunder haptic.

<p align="center">
  <img src="docs/screenshots/storm-lightning.gif" width="280" alt="Animation of a branching lightning strike lighting up storm clouds on the pixel grid" />
</p>

<p align="center"><sub>Lightning strike triggered via Display Lab.</sub></p>

### Tilt, Water on the Glass & Frozen Buttons

- **Gravity Effects:** Rain and snow fall along the sideways tilt of your phone. Hold the phone above you with the screen facing down and drops land on the inside of the glass—splashing, pinning until they grow heavy enough to slide, refracting the scene behind them, and tapping lightly through haptics. Snowflakes melt from their tips into small droplets. The cards are glass too: they keep their content dry, and the water runs on behind their frost as a soft blur.
- **Compass Effects** (off by default): Rain, snow, and fog stand in the world around you, with the real wind and millimeters of the forecast, and the phone is the window into them. Face the wind and drops hit the glass; turn your back to it and they fly away from you.
- **Frozen Glass:** When a city is below 0 °C, the glass buttons in its dock ice over. Pull a button firmly past a normal tap to crack the frost for the rest of the session.

<p align="center">
  <img src="docs/screenshots/snow-tilt.png" width="280" alt="Snow falling at an angle with tilted phone pose and accumulating along card tops" />
  <img src="docs/screenshots/rain-glass.png" width="280" alt="Raindrops beading and sliding on the inside of the glass when the phone faces downward" />
</p>

<p align="center">
  <img src="docs/screenshots/frozen-dock.png" width="360" alt="Close-up of frosted Liquid Glass dock buttons iced over below 0 degrees Celsius" />
</p>

<p align="center"><sub>Tilted snow, water beading on the inside of the glass, and frozen dock buttons (poses and freezing temperature previewed via Display Lab).</sub></p>

### Pixelated Weather Map

Tap the map card to morph into a full-screen interactive map rendered from OpenFreeMap vector tiles and Open-Meteo forecast grids. Switch between **Precipitation** (hourly, plus 15-minute resolution where supported), **Temperature**, **Wind** (animated streaks), and **Air Quality**, scrub the timeline, and watch snow twinkle or storm cells flash inside precipitation.

<p align="center">
  <img src="docs/screenshots/weather-map.png" width="280" alt="Full-screen pixelated weather map over Tokyo with Liquid Glass controls and timeline" />
</p>

### 3D Moon & Detail Sheets

- **Moon:** An analytic ray-sphere Moon with real near-side maria, craters, Tycho and Copernicus ejecta rays, and Earthshine, tilted for your location. Spin the haptic dial or pick any date in the calendar to inspect phases, illumination, and rise/set times across the year.
- **Your own page:** Hold a card to pick it up, drag it anywhere, and pull its corner to make it wide or large. The others make room, the glass stretches with your finger, and larger cards show more: hourly charts, the arc of the sun, a bigger Moon.
- **Detail sheets:** Tap any metric card—Air Quality, What to Wear, Feels Like / Conditions, Wind, Sun Path, UV Index, Averages (compared against 1970–present ERA5 climate normals), Precipitation, Visibility, Humidity, or Pressure—for hourly charts, day strips, and comparisons.
- **Waves:** Cities by the sea, or by a big lake, get a Wave Height card with a five-day forecast behind it, and small wave badges on the maps and widgets. A switch on the card decides whether it also stays in cities without waves. With Settings → Immersive Effects → Moving Water on, the card holds a simulated sea: it breaks on a beach, moves as you tilt or shake the phone, and is as high as the forecast says.
- **What to Wear:** A card tells you what to put on for the next twelve hours and when you will want something else: a jacket now, a T-shirt from noon, an umbrella by evening. From a tank top to a parka it goes in small steps, so a degree more or less never turns the whole picture over. Pull it larger for the hours of the day, or tap it for the coming days and the reasons behind the advice. With Settings → Immersive Effects → Moving Clothes on, real cloth hangs there on a rail, or lies folded on the small card, and swings as you tilt your phone.
- **Living tree:** With Settings → Immersive Effects → Moving Tree on, the large Wind card grows a tree with some 50,000 leaves. It bends in the wind of the forecast and its gusts, goes through the seasons, gathers snow and loses leaves in a storm. Scroll it in front of a low sun or the moon and its leaves light up from behind.

<p align="center">
  <img src="docs/screenshots/hero-moon.png" width="265" alt="3D pixelated Moon detail sheet with phase dial and lunar data" />
  <img src="docs/screenshots/detail-sheet.png" width="265" alt="Averages detail sheet showing pixelated normal temperature band and monthly summary" />
  <img src="docs/screenshots/detail-sun.png" width="265" alt="Sunrise detail sheet showing pixelated solar elevation curve and daylight times" />
</p>

### Postcards

**Send a Postcard** at the foot of a city's page turns its weather into a pixel-art picture to share, in three styles: a paper card with a postage stamp for each of the coming hours, a poster with the hours in a strip of glass, and a panorama that goes through the hours from left to right, with the sun, the moon and the real stars moving on. Each comes upright, tall for a story, or wide, and **Animated** makes it a short film.

Everything is drawn on your phone and shared through Android's own share sheet. For **My Location** the city stays off the card until you turn on **Show City**.

### Home-Screen Widgets

Eight pixel-art widgets, drawn from the forecasts Sleet has already stored:

- **Weather · Small, Hourly and Forecast:** the forecast in three sizes. They keep the look they have always had until you choose another.
- **Weather · Days:** the coming days at a glance.
- **Weather · Your Details:** a city with the measurements you pick, in your order.
- **Weather · Single Card:** any card of the app as a widget of its own, from a round gauge on a single cell to a wide card with the coming hours.
- **Moon:** its phase as it hangs in your sky, with the next moonrise or moonset.
- **Waves:** a window onto a moving sea, with waves as high as the forecast says and lit by the real sun or moon. The moon stands above its light, in its real phase. On a clear night the real stars above it fade out and in.

Touch and hold a widget to edit it: its city, its look (**Sky**, **Glass** or **Tinted** in the colors of your wallpaper), how clear the glass is, and its pixel size. A widget that moves, such as **Waves**, also has a switch **Animated**: turn it off for a still picture that saves battery. When **My Location** is active, setup lets you choose either **My Location (follows you)**—which can follow you to other cities in the background once you grant Android's background location permission—or the city you are currently in as a fixed place that stays put when you travel. Android gives widgets no way to blur or bend the wallpaper, so their glass is a simpler one than the app's. On Android 15 and later the widget picker shows your own city.

### Live Wallpaper

Your city's sky behind the home screen and the lock screen, as it is at that moment. Open it from **Settings → Live Wallpaper**, or from Android's own list of live wallpapers, and choose between two scenes:

- **Sky:** the city's present sky as on its page, with the sun or moon in its place, clouds, rain, snow, thunderstorms and the real stars. If you like, the city's skyline stands at the bottom.
- **Sea:** the same sky over the sea of the **Waves** widget, with waves as high as in the forecast and the sun going down behind the horizon. A city without a sea nearby shows its sky.

It follows **My Location** or stays with a city of your choice. It is drawn only while you see it, a few pictures a second in calm weather and more in rain and snow, and stands still in Battery Saver, with **Reduce Motion** and with Android's animations off. It uses the forecasts Sleet has stored, renewed every half hour as for a widget, and no permission of its own.

### Settings & Accessibility

**Languages:** English, Ukrainian, Belarusian, Chinese (Simplified), Czech, Dutch, Estonian, French, German, Italian, Japanese, Kazakh, Korean, Latvian, Lithuanian, Norwegian, Polish, Portuguese, Slovak, Spanish (Spain and Latin America), Swedish and Turkish. Sleet follows the phone's language, or the one chosen for it in Android's app settings. Corrections by native speakers are welcome.

Open **Settings** from the city list's `•••` menu to adjust **Easier-to-Read Text** (switches smaller labels from DotGothic16 to Inter while keeping pixelated headings), **Glass Opacity** (from clear to frosted), **Pixel Size** (1×–4×), **Vibrations**, **Frozen Glass**, **Gravity Effects**, **Compass Effects**, and **HDR (Experimental)**.

Sleet Weather follows Android's **Remove animations** setting (replacing morphs, stretches, lightning flashes, tilt/water-on-glass, and animated map overlays with calm fades) and includes TalkBack descriptions, roles, state announcements, and 48 dp touch targets across controls and widgets.

<p align="center">
  <img src="docs/screenshots/settings-accessibility.png" width="280" alt="Sleet Weather Settings sheet with readability, HDR, vibrations, immersive effects, glass opacity, and pixel size controls" />
</p>

---

## How It Works

- **One virtual pixel grid:** All shaders are written in Android's AGSL (`RuntimeShader`), evaluated at virtual resolution (one fragment per virtual pixel), and enlarged with nearest-neighbour scaling. Plain UI shapes step their corners in whole cells.
- **8×8 Bayer dithering:** Sky gradients, clouds, the 3D Moon, map overlays, and glass lighting are quantised through an 8×8 ordered Bayer matrix into stepped tonal ramps instead of smooth blends.
- **Real-scene Liquid Glass:** Cards sample a compact, shared hardware-blurred copy of the sky so scrolling stays cheap. Floating buttons, menus, capsules, and the lifted selector lens refract the live rendered scene underneath them, with subtle chromatic separation only on lifted lenses.
- **Cloud light scattering:** Sunlight, moonlight, and lightning scatter through clouds using Beer-Lambert optical depth attenuation, Henyey-Greenstein forward scattering, and multi-scattering octaves. For lightning, the scattered light field is computed once per strike on a background thread into a coarse map that the sky shader multiplies by cloud density.
- **Stepped-leader lightning:** Bolts grow procedurally from a seed as branching stepped leaders; each raster cell records leader and return-stroke arrival times so animation only compares against the clock.
- **Drop physics & optics:** Water on the glass runs a fixed-timestep (1/120 s) simulation with contact-line pinning and mass conservation. Refraction, total internal reflection, and Fresnel highlights are solved per virtual cell on the CPU and looked up by a lightweight AGSL pass.
- **HDR (Experimental):** Off by default and available only on phones running Android 15 or newer that offer HDR headroom and wide colour gamut to apps. When enabled, only light sources (sun, moon, stars, lightning), their light in glass and clouds, touched glass, and storm flashes and the brightest snowflakes on the map rise above SDR white; SDR output remains identical. While it is on, **HDR Intensity** sets how far above white that light goes. 100% is the default look, and the slider ends where the phone's display reaches its limit, at 300% at most.

---

## Install

### Download APK

Prebuilt APKs for **Android 13 (API 33) or newer** are published on the [GitHub Releases](https://github.com/killlilwinters/sleet-weather/releases) page.

Up to version 1.5.1 the app was called **Spark Weather**. Sleet has a new app ID, so Android installs it as a separate app beside Spark and does not carry over cities or settings.

### Build from Source

Requires **JDK 21** and the **Android SDK** (`compileSdk` 37.1, `minSdk` 33).

```bash
git clone https://github.com/killlilwinters/sleet-weather.git
cd sleet-weather

# Build a debug APK and run unit tests
./gradlew --parallel :app:assembleDebug testDebugUnitTest

# Build without background widget location (e.g. initial Play release)
./gradlew --parallel :app:assembleRelease -PbackgroundLocation=false

# Or build an optimised release APK with Display Lab (signed with your debug key)
./gradlew :app:assembleRelease -PdisplayLab=true
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell cmd package compile -m speed -f com.sleetweather.app
```

---

## Privacy, Data & Credits

### Privacy

Sleet Weather has **no accounts, no analytics, no ads, and no API keys**. The full [Privacy Policy](https://killlilwinters.github.io/sleet-weather/privacy/) is linked in the app's Settings too, next to **Licenses & Credits**.

- **Location:** Optional approximate location (`ACCESS_COARSE_LOCATION`, never precise location) is asked for at the first start and used only for **My Location**. If you place a **My Location** widget, or use it for the live wallpaper, and allow background location (`ACCESS_BACKGROUND_LOCATION`), Sleet also reads your approximate location in the background so that it follows you when the app is closed; widgets and wallpapers of a fixed city never ask for or use background location. You can refuse it, switch back to while-in-use in Android's settings, or turn location off in Settings. City names come from Android's geocoder, which on most phones sends the coordinates to a network service, usually Google's.
- **Open-Meteo:** Requests send only the coordinates of your saved cities (and map lattice points when you open the map) to `api.open-meteo.com`, `air-quality-api.open-meteo.com`, `marine-api.open-meteo.com` (to check for nearby wave forecasts), and `archive-api.open-meteo.com` (when viewing climate Averages), plus search text to `geocoding-api.open-meteo.com` when searching for a city. Forecasts, detail data, climate history, and map grids are cached locally to keep traffic low. Wave forecasts are asked for again after three hours at the earliest, and after a day where there is no sea nearby. Where the default wave model has no sea, as for some cities a little inland such as Los Angeles, a second request asks the ECMWF WAM model.
- **Voice search:** The microphone in the city search opens your phone's own speech recognition service, often Google's. Sleet receives only the recognized text, which goes to the city search.
- **OpenFreeMap:** Viewing the map fetches vector tiles by tile coordinates from `tiles.openfreemap.org`, cached locally on disk.
- **On-device:** Sun and moon astronomy and the places of the stars are calculated locally, the stars from a bundled catalog; airport search uses a bundled offline table. **Open in Maps** hands coordinates to your maps app only when you tap it.

### Credits

- **[Open-Meteo](https://open-meteo.com/)** — Weather and marine forecasts, air quality (CAMS), ERA5 historical archive, and geocoding (data licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/); free API for non-commercial use).
- **[ECMWF](https://www.ecmwf.int/en/forecasts/datasets/open-data)** — Wave forecasts of the ECMWF WAM model, through Open-Meteo (CC BY 4.0).
- **[OpenFreeMap](https://openfreemap.org/)** — Vector map tiles ([MIT](https://github.com/hyperknot/openfreemap/blob/main/LICENSE.md)), using the **[OpenMapTiles](https://www.openmaptiles.org/)** schema (© OpenMapTiles, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)) and **[OpenStreetMap](https://www.openstreetmap.org/copyright)** data (© OpenStreetMap contributors, [ODbL](https://opendatacommons.org/licenses/odbl/)).
- **[commons-suncalc](https://github.com/shred/commons-suncalc)** — On-device sun and moon astronomy ([Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)).
- **[d3-celestial](https://github.com/ofrohn/d3-celestial)** — Bundled star catalog: places, brightness and colors ([BSD 3-Clause License](app/src/main/res/raw/license_bsd_d3_celestial.txt)).
- **[OurAirports](https://ourairports.com/data/)** — Bundled airport search dataset (Public Domain).
- **Fonts** (all licensed under the [SIL Open Font License 1.1](https://openfontlicense.org/)): **[DotGothic16](https://github.com/fontworks-fonts/DotGothic16)** (extended for Sleet: Cyrillic at Latin width, Latin letters with marks, and Korean and simplified Chinese characters from [GNU Unifont](https://unifoundry.com/unifont/)), **[Inter](https://rsms.me/inter/)** and **[Silkscreen](https://github.com/googlefonts/silkscreen)**. Their copyright lines and the license are in [OFL.txt](core/designsystem/src/main/OFL.txt).

---

Developed by Opus 5.6, Gemini 4 Neon, and Fable 5.2.

Contributor: [kirillserebrykov](https://github.com/kirillserebrykov).

## Contributing & License

If you'd like to contribute, read [AGENTS.md](AGENTS.md) first—it explains the pixel-grid rules, Liquid Glass components, and verification checks used across the project.

Released under the [MIT License](LICENSE).

Sleet Weather is an independent open-source project and is not affiliated with or endorsed by Apple.
