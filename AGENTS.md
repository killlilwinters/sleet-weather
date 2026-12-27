# Working on Spark Weather

Spark ("Spark Weather", `com.sparkweather.app`) recreates the iOS 27 Weather app on Android as pixel art, with real Liquid Glass. Kotlin, Jetpack Compose and AGSL `RuntimeShader`; `minSdk` 33, no fallbacks for older versions, dark only, no API keys.

Read this before changing anything the user can see. The README describes features; this file describes how to keep new work consistent with them. If you change a rule or a shared component, update this file in the same commit.

## The two rules behind everything

1. **Layout and behaviour come from the iPhone.** Sizes, spacing, order, motion and gestures copy iOS 27 Weather, with 1 pt = 1 dp. Work from real screenshots or recordings and measure them; don't work from memory. If an article disagrees with a recording, the recording wins.
2. **Rendering is pixel art.** Everything is drawn on one virtual pixel grid, with stepped edges and 8x8 Bayer dithering. Don't copy the iPhone's smooth rendering, its icons or its wording: write original text.

### Where Spark differs from the iPhone on purpose

- The sky takes 55% of the main screen's height, more than on the iPhone.
- The current weather sits centred between the status bar and the first card.
- A rising or setting sun goes down beside the header's text and not over the edge of the screen, so that a sunset has a sun.
- The night moon keeps its own place and size, and haze may pass in front of it.
- Icons of unselected segments are grey.
- A city opened from the list has no "<" button: the list button in the dock leads back.
- The cards of a city's page can be moved, and most of them resized, by the user (see Arranging the cards).
- Extra entries exist in the "..." menu: Settings and, in debug builds, Display Lab.
- The Moon sheet glides back to now; the iPhone jumps.
- A city opens and closes faster than on the iPhone. In return it swells a little at the end, once and softly; the iPhone only glides home for longer.
- Between a card and its page there is always the city's living sky. On the iPhone the box is empty and gray for a moment.

## Look

### Pixel grid

- One virtual pixel is `AppPreferences.pixelSizePx` screen pixels (default 5). Settings > Pixel Size sets it from 1x, which is 2 px, to 4x; the default is 2.5x (`PixelScale`). Never hard-code it: use `LocalGlassBackdrop.current?.pixelSizePx` on the main screen and `LocalPixelCell` in sheets.
- Things too small for coarse pixels, such as small header text and dial ticks, stop growing at a `FinePixels` size (`cellUpTo`, or `coarsest` in `PixelQuantizedBox`). Whatever stands in a row of fixed places, such as the wind arrows over a chart, has its size in dp. Check new elements at both ends of the slider.
- Cells set how fine something is drawn, never how far or how fast it moves. Speeds, sway, spacing and streak lengths are the same on the screen at every Pixel Size: far rain and snow are measured in `FALL_UNIT_PX`, the near ones in density.
- Edges step in whole cells. For plain shapes use `pixelBackground`, `pixelFrame` and `cornerInsets` (`detail/DetailStyle.kt`), not `RoundedCornerShape` fills or anti-aliased paths. Paths and path clips are also slow, because the renderer builds a mask for them every frame.
- Gradients are quantised with the 8x8 Bayer matrix into a few tones (`SkyRamp`). No smooth gradients.
- Large header text goes through `PixelQuantizedBox`, the temperatures in the city list too. Outside the main screen pass it `cell`, or it stays at the finest pixels.

### Type

Use `PixelTheme.typography`; never set a font family yourself. Shared sizes: `MetricText` (with `Modifier.snug`) for the square cards, `SheetText` for detail sheets.

- DotGothic16 is the pixel font, for card headings and by default for all smaller text.
- Inter is for the large header: city, temperature, conditions.
- `TypographyMode.HYBRID_PIXEL_SANS` is a readability option that switches the smaller text to Inter. Headings stay pixelated. Check text in both modes.
- In times only AM/PM is set small (`withSmallPeriod`). Units such as mm, km and % are full size on the main screen.

### Colour

Use `PixelWeatherPalette` on the main screen and `DetailColors` in sheets. Several of their colours change with Increase Contrast, so read them where you draw and don't copy their values. White text must stay readable on every sky: glass caps the brightness of what is behind it, so keep that cap.

### Icons

All icons are string grids in `PixelWeatherIcons.kt`: `PixelWeatherIcon(kind)` for weather (20x18) and `PixelTinyIcon(name)` for interface icons (mostly 20x20).

- Reuse an existing icon if there is one. No vector drawables, no Material icons, no emoji.
- New ones share the style of rain, sun and snowflake: chunky, simple, few tones, optically centred, light from the top left. Draw them at their real proportions; squashed icons have been rejected before. Something round, such as a sun, gear or dial, is exactly as wide as it is tall, its hole or pupil included.
- Whoever has to wait for something the app makes sees `PixelSpinner`, eight spokes that turn in steps. Under Reduce Motion there are only words.
- Weather icons and the launcher icon are approved artwork. Show the maintainer a picture and get a yes before changing any of them.
- Launcher icon: a calm close-up of a glass storm cloud with a blurred bolt. The themed (monochrome) version is a whole soft-glass cloud.

## Liquid Glass

Glass refracts what is really behind it, on the pixel grid. Don't imitate it with a translucent fill, and don't write a new glass shader before checking this table. Everything is in `core/shaders` unless noted.

| Need | Use |
|---|---|
| Card on the main screen | `PixelLiquidGlassCard`; a square metric card is `MetricCard` (`app/MetricCards.kt`) |
| Round or pill button | `PixelLiquidGlassCircleButton`; on a city's screen `FreezableGlassCircleButton` |
| Search field or capsule | `PixelLiquidGlassCapsule` |
| Icon selector (cloud, drop, wind) | `PixelLiquidGlassSegmentedPill` |
| Text selector in a sheet | `PixelLiquidGlassToggle`, or `SegmentedToggle` (`app/detail`) |
| On/off switch | `PixelLiquidGlassSwitch`, or `PixelSwitchRow` (`app/Accessibility.kt`). Its track changes colour when the thumb arrives at an end, never on the way; the setting changes once, on release. On is the iPhone's green for every switch (`GlassSwitchStyle.On`), not our blue accent |
| Slider | `PixelLiquidGlassSlider` |
| Small chip or bead | `PixelLiquidGlassControl` with `trackGlassTouch` |
| Panel with text or other controls | `PixelLiquidGlassPanel`, `PixelGlassControlPanel` |
| Menu | `MenuHost`, `rememberMenuTrigger`, `GlassMenus` (`app/detail/MenuTrigger.kt`) |

How it works:

- `HoistedBackdropHost` draws the sky and provides `LocalGlassBackdrop`: the sky at virtual resolution, a small blurred copy shared by all cards, and the whole scene.
- While pages move, the next picture of the sky is painted in bands, one per frame, and shown when it is complete (`SkyBands`). While the sun gives way to the moon, or the moon to the sun, and as long as the disc really moves, the pictures follow each other without a pause and in fewer bands, so that it does not skip up the sky (`SkyPace`). A page that is only held keeps the usual pace. That is the least: while the sky changes between two cities, `SkyBudget` learns from the GPU times Android reports how few bands fit into a frame, and a phone that has the time paints a new sky in every frame. At rest the sky is painted in one go.
- Between two cities, the weather itself changes in stages with the finger (`SkyTransition`, `SkyDirector`, `PagerSky`)—stopping precipitation, moving the sun or moon and light, gathering or clearing clouds, then starting the new precipitation—and follows the same stages on a clock when a city's weather changes in place. Jumps (app start, opening from the city list) show the new sky at once.
- The sun follows the iPhone's arc by the share of the day that has passed (`SkyDisc`, `dayProgress`): in over the left edge, in the middle at the top at midday, out over the right one. The numbers are measured on three iPhone screenshots.
- Without Compass Effects (see The world around the viewer below) rain and snow fall down the picture and to the side the phone is tilted to (`FallLean`), at both depths alike. With the phone upright rain falls straight down, whatever the wind; only snow drifts a little with it. Only the sideways tilt counts, so a phone tipped back or lying on a table changes nothing. A level phone gives exactly the upright picture, and so does Settings > Immersive Effects > Gravity Effects when off: that one switch rules the lean, the water on the glass and Compass Effects, through `ScreenGravity.isEnabled`, and no motion sensor listens. What moves is added up over time (`SkyFlow`): never multiply the time by a speed or a slope that can change, or everything in the air leaps.
- Snow sways slowly at both depths: a flake makes less than one wide arc on its way down. Faster looked like dancing.
- With the screen turned towards the ground, rain and snow come out of the picture and land on the inside of the glass (`DropTilt`, `GlassHits`, `GlassDrops`): see Water on the glass below.
- Cards are cheap frosted glass over the shared blurred sky. Their sky, frost and light are layers of their own: a card that only moves is not recorded again. Floating controls refract the full scene, so text and icons bend at their rims.
- Glass outside that host needs a backdrop: `RecordedBackdropProvider` with `recordBackdropOnce`. Several small controls side by side share one blur (`FrostedBackdrop`, `rememberSoftBackdrop`), since the number of blurs costs more than their size.
- Glass must never sample itself.
- The resting edge of cards and of the selector's track is only ever light. A dark contour there reads as a black outline on a bright sky.
- Buttons, capsules and menus are told from what is behind them by their lighter body (`clearGlass`, the curve measured on the iPhone), not by a bright border: their edge (`glassEdge`) is only a faint glint along the top and the bottom. The PDF says diagonal and a weaker bend; `GlassClearStyle` follows a screenshot of the iPhone instead.
- A rainbow appears only at the edges of a lifted lens, not on resting glass.
- Lifted lenses stretch what is behind them out to their left and right ends. An approved look is corrected in place, not redrawn.
- **On/off switches** follow the iPhone's: a line of the track's colour runs along the lens' rim, the thumb can be pulled some 12 dp past either end, and every touch turns the switch over on release, also one held still or pulled against its own end (`GlassSwitchMotion.letGo`).
- Touched glass lights up evenly as if from behind, and gives elastically towards the finger (`TouchShine.kt`). A panel with text gives far less than a button, by a few dp whatever its size (`PanelGive`), and not for what a list on it scrolls by. Its text keeps its shape.
- Whatever depends on how the phone is held asks the one `ScreenGravity` (`rememberScreenGravity`): `listen(this, true)` only while it is needed, then `read(frameNanos)` once a frame. Don't register sensors yourself. The Display Lab sets a pose in place of the sensor.
- `AppPreferences.tintAmount` is the user's glass opacity: 0 (default) is clear, 1 is milky. New glass must follow it; see `GlassClearStyle`, `GlassControlStyle` and `GlassPanelStyle`.
- Compiling a shader takes milliseconds. Never do it while drawing, and share one between elements that come in numbers (`SharedGlass`).
- Create shaders with `hdrAwareShader(...)`, not `RuntimeShader(...)`, unless they only move pixels around.

### Water on the glass

Hold the phone above you, screen down, and it rains onto the glass: drops splash, sit, slide to whichever edge is lower and run off; snowflakes land, melt from the tips and leave a small drop. Settings > Immersive Effects > Gravity Effects turns it off, and so does Reduce Motion: then nothing of it runs.

- **What lands** comes from one of two sources and is handed in at `GlassDrops`: with Compass Effects from the world around the viewer (`drop`, `flake`, `graze`), and otherwise from the picture, as in the next point. The water itself knows of neither. How drops hit, sit, bend light, join and run is approved: feed the simulation, never rework it, and prove with `GlassDropPreview` that the same drops still give the same pictures.
- **From the picture, only the screen-down side counts.** `DropTilt.towards` is 0 for a phone held upright, tipped back or lying on its back, with a dead zone of about 7 degrees past upright, and eases in from there. Everything else follows from that one number: how much streaks foreshorten (near rain in `PrecipitationSimulation`, far rain in the sky shader), how many drops land, and nothing at 0. Never add a second switch or a jump to it.
- **Physics** is `GlassDropSimulation`: plain arrays, dp and dp³, a fixed step of 1/120 s, no allocation. A drop is pinned until its weight along the glass beats the hold of its contact line, so big drops go first and tiny ones never; water is neither made nor lost (`water() + dried + ranOff`). `DropPull` says where they run: the true pull facing down, straight down the picture otherwise, so drops left on the glass run off when the phone comes upright.
- **Optics** are worked out on the CPU, once per cell (`GlassDropRaster`, `DropOptics`: Snell, total reflection for the dark rim, Fresnel), into one int per cell. `GLASS_DROPS_AGSL` only looks up what a cell shows, in steps through the Bayer matrix. The scene behind is drawn for it one pixel to a cell.
- **Fog**, with Compass Effects, leaves droplets that grow within a second or two, stay some ten to twenty and dry again (`condense`). They are ordinary drops, only small, and are never felt.
- **Cost.** `GlassDropOverlay` exists only while there is water, redraws only while it moves, and its frame loop sleeps when the sky is dry and the glass too. At most 128 drops and beads, and no new drops on a glass that holds 40, or 60 in a downpour (110 in one from the world around the viewer, `FallScales.FULL_AT_CLOUDBURST`).
- **It lies under the cards, the dock and menus**, takes no touches, and does not move or stretch with the pages. Cards are glass and shelter their content: water is seen only beside them and on the header, cut at a card's edge as the card moves (`GlassDropShelter`, from the same `WeatherCardBoundsRegistry` that rain goes by). It refracts `sceneLayer`, so it must stay outside it, and the cards are cut out rather than drawn over it. Behind a card the water goes on as soft moving light: it is painted into the shared sky just before the frost's blur (`drawWaterBehindFrost`), on the sky's ticks, so it costs no pass of its own. Keep it faint enough for the grey figures over it.
- **Haptics** (`GlassDropHaptics`, `DropTickGate`): a tick far lighter than a button's for a drop that lands, lighter still for snow, never two within 90 ms and about three a second in steady rain, six in a downpour. Above light rain (`downpourOf`) more drops stay, every small one splashes, and those are felt too, softly: it should be like standing under an umbrella. Drops land, and are felt, at intervals drawn by lot (`FastRandom.wait`) and in waves (`Gusts`): an even rate or a fixed limit ticks like a clock. Sent as touch feedback, so the system's setting decides, and silent while Vibrations is off in Settings.
  With Compass Effects a drop is felt by its push, mass times speed (`feltOf`), and it is a downpour by the millimeters that the glass catches as it is held (`FallAround.caughtMm`).
- Look at a change offline first: `GlassDropPreview` renders the simulation over any screenshot (`DROP_PREVIEW_OUT`, `DROP_PREVIEW_BG`, `DROP_PREVIEW_PX`).

### The world around the viewer

Settings > Immersive Effects > Compass Effects, off by default and only on phones with a gyroscope and a compass. The viewer stands in a world in which only rain, snow and fog exist, and the screen is the window into it. It deliberately replaces three rules that hold without it: rain follows the wind, every side of the phone counts and not only the one facing down, and a level phone shows the wind too.

- **One velocity, no cases.** Terminal speed by size, plus the wind the thing can follow, minus the walk of the viewer (`FallAround`, `FallKind`). `WindowView` turns it into the picture: direction and length of a streak, where they all come from, how a drop grows, and how many go through the glass and how hard are all read off that one vector. Rain in the face, from the side, from behind and overhead are not told apart anywhere. Don't add a branch for one of them; if a pose looks wrong, the vector is.
- **Where the numbers live.** `FallPhysics` holds what is measured outdoors, in SI units, and each function names its source. `FallScales` holds every place where the app is not to scale, each with its reason. A number that is neither does not belong in the code. `FallRate` turns the forecast's millimeters into the share, and back.
- **World-fixed.** `PrecipitationField` keeps every drop at a place in the world, in meters, in three nested cubes around the eyes; what leaves a cube comes in on its other side, out of sight. A turn moves nothing but the view. Positions are added up step by step: never multiply a time by the wind.
- **Turning is the gyroscope's, north is the compass's** (`PhoneAttitude`). A compass that corrects itself turns the world by at most 8 degrees a second. All of it is rotations and directions, never a heading and a pitch, or it leaps overhead and at north. An unsure compass takes force from the wind (`trust`), and an unknown one all of it. Magnetic north is corrected where the phone's own place is known. The sky, sun, moon and clouds never turn.
- **What lands is sent.** `FallAround.arrivals` gives the flux through the glass, and `Flights` sends that many drops so that each hits it. Behind the viewer's back rain stops, by where the glass faces and not by a limit; only what is light enough swirls back (`FallPhysics.swirls`), which is snow. Dry flakes bounce off and wet ones stay (`sticks`), by the wet-bulb temperature.
- **Walking** (`WalkingPace`) is recognized by the even beat of steps, and its rate gives the speed. Acceleration is never added up. It goes where the viewer looks through the phone. No step sensor: it would need a permission.
- **Missing data** is no wind, and the present look by weather code. Nothing is assumed.
- **Off costs nothing**: no field is made, no other sensor listens, and rain and snow are drawn as before.
- `FallPreview` draws all situations offline (`FALL_PREVIEW_OUT`, `FALL_PREVIEW_BG`, `FALL_PREVIEW_PX`, `FALL_PREVIEW_ONLY`), and the Display Lab has the weather, the pose and the walk on sliders.

### Water in the wave card

There is one Wave Height card, and Settings > Immersive Effects > Moving Water says what is in it (`AppPreferences.waveForm`, stored as `wave_form`): off, the default, a line of small crests, and on, water that moves with the phone. Both are the same card (`WaveHeightCard`) with the same words in the same places, the three sizes of the square cards and one stored size, so the switch changes what lies behind the words and moves no card. Nothing on the page chooses between them. All of the water is in `core/shaders`.

- **The simple form** (`WaveCrests`, `Crests`) is a contributed design: a repeating crest that is as high as the waves are up to 3 m, and no chart. A size only enlarges it as a whole or shows more of it. It costs what any card does.

- **It is simulated, not drawn.** `WaterTank` is a tank seen from the side, filled with parcels of water (FLIP on a grid of about 100 columns, fixed steps of 1/120 s, arrays only). It overturns, splashes, hits the walls and keeps its volume. A height field costs a fiftieth, but it cannot break, so it never looked like a sea. Never add sine waves, or a line of foam, on top.
- **The sides of the card are the walls of the tank** (`WaterWalls`), wherever `GlassCardFrame` has them, so water runs into new room, piles up before a side that comes in, and sloshes until it rests. The tank is made once for the largest card, and its lengths are the same in dp at every size: a larger card shows more sea and not a larger picture of it. Never restart or stretch it for a size.
  - A side that goes out is there at once. One that comes in gathers speed as on a spring and has a limit, or the jump with which a finger takes the grip would hit the water like a hammer.
  - Where both sides move alike the card is only carried (`WaterPlace`), and the water feels a small part of that.
  - A deeper tank needs more water: `WaterWalls` pours it in at the bottom and lets it out, so that the level rises and falls like a tide. Every parcel is accounted for (`poured`, `drained`, `spilled`).
  - Water is seen in the frame after its order, so its walls go where the card will be then (`foresee`).
- **Waves** (`WaterWaves`) are pushed in on the right: several trains of different lengths that all run to the left, each growing and fading by itself, so no two waves are alike. They are steered by the height that is measured in the tank, so more meters are always more sea (`heightOf`). On the left the sand rises out of the water as a beach (`WaterBed.beach`): there they grow steep, break and run up it, and it takes their force away. A tank with a wall in place of a beach, or with waves longer than itself, only rocks to and fro and shows one picture over and over; `WavePattern` measures that, and a test holds it for every size. The forecast has no wave period: it follows from the height. The deep side is on the right because the moon and a setting sun always stand there, and so that the grip of a card moves the sea and not the sand.
- **The phone** acts through `WaterPull`: its tilt, and the push of a swerve or a shake, both limited. The push comes from `ScreenGravity` (`listenToPush`, `readPush`) and is asked for only while the water moves. With Gravity Effects off the water stays level, waves come in as before and no sensor listens. On a table it rests level.
- **Foam** (`WaterFroth`) is born only where water breaks, collides or closes over air. It is spray, foam and bubbles, each with an age of its own. A calm sea has none, and small waves have a little where they run out over the sand.
- **Light** (`WaterField`, `WaterLight`, `WATER_AGSL`): absorption by depth, bent sun rays, Fresnel, light through thin crests and the glint of the city's own sun or moon, all taken from the scene of its sky. The rays are traced on the CPU, since each ends somewhere else than it began and a shader cannot scatter; everything else is worked out by the GPU for each cell. Whatever is bright, such as foam, dry sand or a sun behind the water, is dimmed behind the words that are shown at that moment (`WordsOverWater`), never the water itself.
- **The model is clear water at a clean beach of pale sand.** `WaterOptics` holds what a dp of water takes of red, green and blue; the proportions are those of clear coastal water, and only the distances are shorter, since a card is no sea: some 30 dp do what several meters do outdoors. Under a low sun the light that arrives has lost its blue already, so there the water keeps the red.
- **Sand** has the color of its light: pale gold by day, golden under a low sun, silver under the moon, muted under a closed sky, and never brown or olive (`WaterShineTest`). It is laid out dry and then seen through the water over it (`uSandTakes`, `uVeil`), so it turns turquoise and then as blue as the sea by itself. It sends light back up into shallow water (`SAND_SENDS`). Nets of light wander over it, and here and there lies a bit of shell.
- **Only water that is there is seen.** Above the edge of the water a look goes on to the back of the tank until it meets its surface or the sand; where the water has run away there is bare sand up to the back glass. `WaterSightTest` compares every cell with the parcels, for all tilts and sizes.
- **On the beach the sea thins out to nothing.** It never ends in a line, in a step or at a wall: that was seen at once as a pane of glass. A sheet there is as thick as the parcels that lie on the sand (`WaterField.lieOnSand`), so it runs up, drains and is gone as they are; nothing limits how fast its edge may move, and nothing holds water where the tank has none. It goes from wet sand through turquoise into the sea within its last 11 dp (`THIN_FROM_DP`, `THIN_TO_DP`), foam on it tears into a lace, and small waves are no higher than it is thick. The tank knows of no depth, so a slow noise has the edge ahead here and behind there (`TONGUES_DP`). Sand stays darker for `DRIES_S` where water has been. Beyond the left wall the beach goes on and rises (`APRON_DP`), or the sea would be seen twice in the wall's mirror. `WaterEdgeTest` looks for scraps, steps, straight edges and jumps.
- **What is behind the card shows through** where water is thin: right under the surface, in what has been thrown up and in drops. It is the real sky (`skyLowResLayer`), sharp and shifted by whole cells: by the slope of the small waves, and at the edge upside down as in a lens. Deeper it is swallowed within some 25 dp (`CLEAR_DP`), so the sea keeps its own colors. The sky keeps its picture as a texture only while a card reads it (`readSky`), or its shader would run once more for every card and frame. Never sample the card's own glass, and don't use a blur. Under Reduce Transparency the water is opaque.
- **A sun or moon behind the water shines through it** at any depth. Its place, size and brightness are those of the scene (`backdrop.lights`), and what comes straight is the sky itself, taken from where the waves bend a look to: so the disc breaks up and wanders. The more water there is, the softer, dimmer and bluer it gets, and what the water throws out of the way glows around it down to the bottom. All of it is a function of the disc's distance, so it comes and goes with the scroll without a step. A flash of lightning does the same. Without a light behind the card the sea is the same to the last bit, and opaque water has none.
- **HDR.** Above white are only the glints of the sun or moon on the waves and the disc's light that comes through the water, both from `LightBehind.giveRoom` and never brighter than the disc; a moon's glints stay far below a sun's. Foam, spray, drops, sand and the sky on the waves never are. Without HDR both limits are exactly 1.
- **`WaterPainter` repeats the shader in Kotlin**, for previews and tests, with the same numbers (`WaterOptics`). Change one and you change the other. The two differ in one or two of a hundred cells, by one tone of the dither.
- **Cost.** One background thread (`WaterThread`) moves the water and writes down what is to be seen of it in a small picture of numbers (`WaterAtlas`), some 200 by 300, made once for the largest card and the same at every Pixel Size. The GPU makes the picture from that, one pixel to a cell and for the card as it is in that very frame (`WaterDrawing`), so a side that is pulled never leaves a gap. Its program is long, and a phone pays for that length in every cell, also for what a cell skips: so the look at the surface behind the edge is one loop, and `shade` is called from one place only. Don't split it into two programs: the second pass costs what they save. The main thread only reads the phone and hands over the last numbers (`WaterInCard`). Nothing is allocated while a card is pulled but the small object that a new texture needs. It runs only while the card is on screen, the page is at rest or scrolls, and nothing covers it (`WaterStage.mayMove`). The shader is compiled in the first frame (`WaterRehearsal`), and only with Moving Water on; whoever turns it on has it compiled in Settings, once the switch is at rest. A page that gets its water while something covers it, or that waits beside the current one, works out one picture and then stands still, so a page never comes in with empty glass. Under Reduce Motion it is one still picture for each size.
- **The simulation knows nothing of Pixel Size**: the same sea moves the same way at every setting and frame rate.
- **Look at a change offline first**: `WavePreview` renders calm to rough, day to night, a tilt, a swerve, a shake, flat, upside down, and every size and way to pull a card (`WAVE_PREVIEW_OUT`, `WAVE_PREVIEW_ONLY`, `WAVE_PREVIEW_PX`, and `WAVE_PREVIEW_FILM=1` for films). The Display Lab sets a height and swerves or shakes the phone.

### Approved: do not change

- **The selector bubble** in `PixelLiquidGlassSegmentedPill` and `PIXEL_SEGMENTED_LENS_AGSL`. Icons keep their size inside the lens, colours split only at its left and right edges, and the track inside is a soft step of shade without a border line. Springs (damping/stiffness): 0.82/240 moving, 0.88/900 dragging, 0.78/280 lifting. After any change to shared glass code, hold a drag half way between two icons and compare it with a picture from before.
- **Menu motion** in `GlassMenuMotion.kt` and `GlassMenuStretch.kt`. The numbers are fitted to iPhone recordings, so change them only with such a recording at hand.

### Frozen glass

In a city below 0 °C (`tempExactC`, unrounded and never the displayed unit) the glass buttons of its dock ice over.

- **Existing glass stays untouched.** Frost is a picture that lies between the usual glass and its icon (`FreezableGlassCircleButton`); no glass shader knows of it. The only thing it changes in `PixelLiquidGlassCircleButton` is how far the glass gives way to a drag, through `yieldTo`, which is null for everyone else.
- The selector bubble, cards, menus, sheets, the map and the city list never freeze. Cards were tried with frost and stay clear.
- All numbers of the look and the pull are in `FrozenGlassStyle`; tune them there. The frost is subtle: a second look should find it. The middle stays clear for the icon.
- `FrostField` draws the frost once per step of strength into a bitmap with one pixel per cell. No shader, and nothing per frame at rest.
- `CityFrost` moves it with the pages by `PagerSkyPosition`, like the sky, and is read only while drawing.
- A pull far beyond a tap breaks the ice. `ThawedGlass` remembers it per city and button until the process ends, and never on disk.
- An unknown temperature is no frost. To test, Display Lab sets a temperature for the ice of the last city seen, and for nothing else.

### Lightning

A thunderstorm mostly flashes inside its clouds; about one strike in five is a bolt (`StormSchedule`).

- **A bolt grows.** `StepLeader` grows it from a seed the way a stepped leader does: tips advance together, fork and keep apart. On screen it is a snap: the leader comes down in uneven steps for 100 to 150 ms, the return stroke races up from the ground and is the brightest moment by far, branches go out first, and some bolts flicker once or twice down the channel alone. All of it is over in about half a second (`StrikeTimeline`). Every cell knows when the leader and the stroke reach it (`BoltRaster`), so drawing only compares with a time and no branch is there before its fork.
- **Made once per strike, never per frame.** `SkyLightning` has the channel and its light made on another thread before the strike is due (`StrikeArt`). `CloudScatter` works out how the clouds scatter it, on a coarse map: a line light, Beer-Lambert, Henyey-Greenstein and octaves for multiple scattering. The shader only multiplies by its own cloud density and the stroke's brightness.
- **`CloudField` repeats the shader's clouds in Kotlin.** Change `sampleCloudDens` and it must follow.
- **A storm between two strikes costs what any sky does.** Lightning's shader code is in `SkyLightningShader.kt` and goes into a second copy of the sky (`withStrikes`), drawn only while something is lit. Add to it there, at the `//@strike:` marks, never to the plain sky.
- **Limits.** Never more than three rises of light in a second (`MOST_PULSES`, `MIN_QUIET_S`) and never a white screen: the sky goes up to `STRIKE_PEAK` only where the light reaches. The channel comes down beside the header (`KeepClear.HEADER`), and the cloud right behind it is held back (`keepReadable`). None under Reduce Motion, and none begins while the weather changes.
- **Glass** takes the stretch of the channel nearest to each piece (`SkyLights.lightningBeside`). No glass shader knows of bolts.
- **Felt** is only a bolt, with its return stroke, on a city's own screen at rest (`LightningControl.mayBeFelt`). It is one strong kick and a short fading rumble (`ThunderScore`), never a knock per flicker, played by `ThunderHaptics` with what `HapticMeans` finds: primitives, else amplitudes, else one long buzz and ever shorter ones. Use `HapticMeans` for new effects too, and never choose by phone model.
- **HDR.** A storm asks for `STORM_HEADROOM` for as long as it lasts, never per strike. The channel's core takes all of it (`LightLevel.LIGHTNING`), branches less by their current, and the other lights of that sky keep their usual room.
- Display Lab strikes a bolt or a cloud flash on demand.

### Menus

Every menu grows out of its button and shrinks back into it, and the button is hidden meanwhile. To add one:

1. Create it with `rememberMenuTrigger(host, glass, content) { MenuSpec(...) }`.
2. Put `turnsIntoMenu(trigger)` on all of the button; this measures and hides it.
3. Call `trigger.open()` on tap, and add `opensMenu(trigger)` for press, slide and release.
4. Make sure the screen draws `GlassMenus(host, glass)` last.

The stretch, highlight, haptics, cancelling and Reduce Motion then come for free. Don't use `DropdownMenu` or Material dialogs.

## Screens and their parts

- **Portrait only**: both activities are locked to it in the manifest. Android ignores the lock on tablets and unfolded phones, so layouts must still not break when they are wide.
- **Main screen** (`Phase1ShowcaseScreen.kt`; the name is historical): pager of cities, collapsing header, hourly card with the selector, 10-day card, map card, metric cards, footer, dock.
- **City Landmarks** (`CityLandmark.kt`, `SkylinePainter.kt`, `LandmarkArt.kt`), designed by [kirillserebrykov](https://github.com/kirillserebrykov): optional under Immersive Effects, off by default. Every city has a pixel skyline in the gap above its first card.
  - **Which one.** The nearest city centre in `Landmark` (within 4 km for a saved city, its own radius for GPS), never an airport, and nothing until "My Location" is located. All other cities get a town made up by `CitySkyline.kt` from the city's name. One city has one skyline: "My Location" takes that of the saved city it stands for (`LocationList.standsFor`), else the one its name gives. Small corrections of a fix change nothing (`skylineAnchor`). A test asks every centre in the table for its own landmark.
  - **New drawings.** Append entries to `Landmark`, because the ordinal seeds the roofs around it. One Kotlin object per drawing in the country's `*Landmarks.kt`, at most 49 cells wide and 39 high, with the peak in the middle column of the first row. All drawings so far are approved: don't redraw them. Keep the list in the README up to date.
  - **Grid** (`SkylineGrid`, `SkylineFrame`). A cell of the art is one cell of the screen, or a whole number of them, on the sky's own grid, and dither, haze and snow are worked out in the final cells. A wider picture gets more houses at its ends, never wider ones. The next larger whole number is taken wherever the text above leaves room for it and 100 columns of the art remain. Only where even one to one is too high (4x on most phones) are rows and columns left out, down to 24 rows, and below that there is no skyline. Never take smaller cells than the rest of the screen. What the card's edge is off the grid goes under the card.
  - **Every wall is opaque.** Distance and fog are the color of the sky mixed in (`SkylineLook.sky`), never transparency, or sun, stars and flakes shine through.
  - **Weather by the sky's own signs** (`SceneSky`): sunset colors by the condition, and snow on roofs or rain in the air only if it really falls. Snow lies on every ledge, slope and dome, but not on masts and the tip of a spire.
  - **Changing weather** follows `SkyStage`, which `SkyDirector` keeps on its ticks: light once it is dry, roof snow last to come and first to go. Two finished pictures with the same outline fade into each other; nothing is painted for a step, and a change in the middle of another starts from the picture as it is. A page that nobody sees just has the new one.
  - **Cost.** Painted once per look on another thread and drawn as one small picture in a layer of its own, which a scroll only moves and fades. A new picture comes up softly; at a start the splash screen waits for it, at most 0.4 s. Off, none of it exists.
  - It takes no touches and never moves the header or the cards. It fades with the unrounded way of the title, before the text reaches it, and with the page behind the map, and Increase Contrast shades it as it does the sky (`CONTRAST_SHADE`).
- **Start** (`StartState.kt`, `MainActivity.kt`): the splash screen stays until the stored cities, forecasts and settings are read, so the first frame is the right city with its own sky. Never draw a stand-in scene and then replace it. A city without a forecast yet has an empty sky with the real sun or moon, "--" and no cards (`clearSky`, `isLive = false`).
- **Location** (`LocationAccess.kt` and `LocationList.kt` in `core/model`, `LocationControl.kt`): Android's own question comes up over the first frame, by itself once per installation and never again; after that only the switch in Settings asks. What Android allows and what it does not tell (asked, turned off in Spark, no longer asks) meet in `locationAccess`, a table with tests: change it there and nowhere else.
  - **"My Location" is in the stored list exactly while the location is on** or the question is open. Until the phone is found it `isLocated` nowhere: an empty sky by the phone's time zone, a short note, no request, no pin. Never show Los Angeles for it.
  - **Off**, it leaves the list with all that was stored for it. Los Angeles (`defaultCity`) is then a city like any other, and comes in only where no other city is left. The last city cannot be removed. The dock has no arrow, and its button goes to the first city.
  - A widget of "My Location" keeps its choice and says "Location off".
- **City pages** (`CityPage.kt`): the pages beside the current one are built ahead, one part per frame, while the pager rests (`PageAssembly.kt`). Nothing on a page may read which page is current, and new data waits for the end of a swipe (`awaitRest`). A new card becomes a `PageCard` in `core/model`, and `PagePlan` turns the user's order of the cards into parts, one per row; a card that is long because of what lies outside the window is two (`FirstPicture`): the first frame composes only what it shows, with the full room for the rest. Pages further away than next door stop at what fills the screen.
- **Arranging the cards** (`app/cards/`) has a section of its own below.
- **Cards** keep their title pinned while they slide under the header: use `PinnedCardColumn` and `CardPinning.kt`.
- **Ends of a scroll** stretch with Android's own overscroll effect everywhere, and not at all under Reduce Motion. Don't switch it off or imitate it. Glass may refract a layer that has stretching content inside. Rain and snow are drawn apart from the pages, so `SceneStretch` stretches both layers alike: the pager and its pages report to it (`ofPager`, `ofPage`) instead of drawing an effect of their own. Never share one overscroll effect between scrolls: each page takes its own from `ofPage`, or Compose crashes when a page comes back. Whatever else is drawn over the cards from outside must use it too.
- **Scrubbing the dots** (`PageScrub.kt`): a finger moved along the dock's middle button changes the city every 18 dp, right for the next one, with a tick and the dot at once. The pages follow on one spring for the whole scrub (`PageGlide`), so a new goal never costs them their speed; the sky and the ice go to the scrub's goal. A tap still goes to the first page, but never after a scrub.
- **City list** (`WeatherLocationsScreen.kt`) and the pinch or tap morph between it and a city (`WeatherMorphContainer.kt`). It is composed ahead behind the city, part by part (`CityListPart`), after the pages are done.
  - **The flight between a card and its page** (`CityFlight.kt` for the numbers, `WeatherMorphContainer.kt` for the drawing). It departs from the iPhone on purpose: quicker, and with a small swell at the end where the iPhone has a long glide.
    - **One number, t,** from 1 (card) to 0 (page) says everything on screen. `FlightPath` moves it by a curve with a fixed length: 0.30 s after a tap, 0.27 s after a pinch; the maintainer has approved that speed. It is quickest within the first 90 ms, then only slows down, and it ends exactly at its goal with no speed left. No spring here: a page that shoots past the edge of the screen has to be stopped there, which was seen as a jolt, and the rest of the spring was 0.2 s in which nothing moved.
    - **The swell** (`FlightSwell`) is added to the size about the middle, never to t: a page gets 1.4% larger than the screen, whose edges cut it, a card 2.5% smaller than its place, and then each comes home, once. It sets in while the flight still slows down, so nothing stops and starts again, is at its most just as the flight lands, and is over 0.27 s later. The city can be used from the landing on (`inMotion`); only what costs frames waits for the end of the swell (`isUnsettled`), such as building cards, the frost, and water in cards. Whoever takes over goes on from the size and speed it has.
    - **After a pinch there is no such dip.** A pinched city is smaller than its card, so the fingers have taken it back already. Its width is one curve (`forwardPath`, `FORWARD_S`): on at the speed of the fingers, one turn, forward into its place. t gives only the proportions and the place then. With a dip after it, the growing and the dip cancelled out and the city stood still for 0.1 s before it settled, which was seen at once. A page that is opened again carries the fingers' speed past the screen (`carryOn`). `PinchReleaseTest` has both.
    - **The first frame moves already** (`FlightClock`), and the frames in which the page is composed count as one each, so the quickest part of the way is not skipped. Otherwise it goes by the clock, never by frames.
    - **Any flight takes over** the place and speed of what was moving before, a pinch in all of its size, place and turn. A city that is on its way home when another is tapped goes on by itself, as its own flying card and from exactly the size and place it had (`letGoHome`); so there are two of those (`FlyingCard`), and the list stays dimmed until both have let it go.
    - **The page is opaque and there from the first frame**, cut to the container. On top lies the city's sky, which thins out as the page's text comes (`cardSkyAlpha`), and the card's text, which is gone before that. Never fade the page in, and never put a plain sheet in between: that was a gray, empty box with the other cities showing through.
    - **One sky changes its framing**, from the card's to the page's and back (`CitySkies.inFlight`, `FlightMotion.skyShare`): clouds, light, sun or moon go over from one to the other in cells of the usual size, and are the page's own when the page has hardly begun to show through. So the two never cross-fade as different pictures, and there is one sun or moon. Never stretch the card's picture instead: its clouds became a flat field of coarse cells.
      - **The clouds are the same on both sides** because `SkyHandover` carries their moment along: `giveToPage` as a card opens, `takeFromPage` as a page leaves. Take both ways, or they leap.
      - **Rain and snow** of the card stay until the page's own show through (`uFallLight`), or a dark storm is bare for a moment. The stars change over while none are lit (`uStarLight`).
      - **It is paid for by the others.** While this sky is painted (`paintsSky`, `isCovered`), the page's and the list's stand still, and once the framing is the page's its finished picture is used and nothing is painted. Painting all of them took 24 to 30 ms a frame on a Snapdragon 845.
    - **The corners** keep their share of the way (`FlightMotion.corner`) and don't disappear in the last frames.
    - **Nothing on the page changes with t.** The dock is a part of the page and is uncovered by its lower edge; only a pinch fades it. The page has no texture of its own around it: the scene inside has one already, and rain would have both painted anew in every frame.
    - **What a tap sets off waits until it can be afforded.** The page stays drawn at no opacity under the open list: taken out, the renderer forgets it, and recording it again cost the first frame 20 ms. The lower cards of a page beside are built after the landing (`PageAssemblies`). The new city's sky is painted in the first frame and its blurred copy for the frost in the second (`isFlying`), both still covered by the sky in flight, so `cardSkyAlpha` must stay 1 for that long; then the frost stands still until the page has landed.
    - **No shader is compiled in flight.** The GPU has another program for each way that a picture can be cut and faded, so `FlightRehearsal` draws a few moments of a flight behind the opaque page while the list is made ready, and `LightThroughGlass.warmUp` its rim and veil. Whatever draws something new in flight needs a moment there. Within two pixels of the full screen the page is drawn whole, and corners are never cut below half a pixel: either would need programs of its own.
  - **Living skies** (`CitySkies.kt` in `core/shaders`): each card is a window onto the top of its city's own sky, drawn by the main screen's sky shader and always moving, in edit mode too, as on the iPhone. `asCardSky` changes a few numbers of that shader for a wide, low card, and `CardSky` puts the sun or moon in it; change the main sky and look at the cards too. Each city has its own stars and its own moment of the clouds, or neighbours with the same weather look copied. Lightning only flashes in the clouds there. A sky is painted for the full card and only cut off where the card gives up room, as in edit mode: painting it anew for every size between costs the motion its frames. All cards share the compiled shaders and one clock and have together no more cells than the main sky, which stands still meanwhile. At rest they are painted in one frame per tick; from a touch until things have settled they take turns. They stand still under a sheet, while the list is hidden and under Reduce Motion. Widgets don't use them: see Widgets below.
  - **Edit mode** (`EditMotion.kt`) is one spring for everything, fitted to a recording of the iPhone: cards go from 121 to 70 dp and give up 36 dp at each side, their content stays where it is and is cut off below, and the controls slide in from outside the screen. "My Location" only gets lower. The search bar stays, and the check mark is on plain glass.
  - **Swipe to delete** (`SwipeToDelete.kt`, sizes in `SwipeBin`): the card stands 70 dp aside for the red bin, which stretches as it is pulled further; a card pulled almost out of the row deletes its city on letting go. The minus of edit mode opens the same bin. Only one is open at a time.
  - **A new user has one place**: "My Location", or Los Angeles if they refuse it (see Location above). Never add cities for them (`DefaultLocations.initialList`). Whoever had the three cities of versions up to 1.3 keeps them, with their old ids (`searchId`). So everything must work with a single page: the dock then is a round button with just the arrow.
  - **No city twice** (`SamePlace.kt`, `LocationList.kt` in `core/model`): as on the iPhone, the city one is in cannot be added, nor one that is in the list. Its search result has a check mark for the "+", says where it is and opens that card. A saved city the phone comes to is hidden behind "My Location", which stands for it on every page, dot, card and map pin. It is never deleted for that: `allLocations` is what is stored, `savedLocations` what is shown, and once the phone leaves, the city is back in its place. Edits go through `LocationList.afterEdit`, so that hidden cities survive them. Widgets and their city picker know all stored cities, because a widget of a city stays there and one of "My Location" does not.
  - **Looking is not adding** (`CityPreview.kt`), as on the iPhone: a tap on a search result opens the city's page as a sheet over the search, with a glass X and "+" in its corners, and only a "+", there or in the row, adds the city. It is the sheet of the details (`CityPreviewSheet` in `DetailSheetShell`), so that nobody takes it for a city of the list: same edge, same pull, closed from its header or from the top of its page, never by a pinch. The page stays the main screen's own, as tall as the window, and only its picture moves (`movesPicture`). It is made part by part and drawn once below the screen before it comes up (`isSheetWaiting`). From the tap until it lies still, nothing in the list under it is laid out or painted: the keyboard is sent away at the tap and its room is held (`HeldInsets`, `isSheetComing`), and whatever in the list asks whether something moves asks for `isSheet` first. All of the search painted anew was a late frame each time. The sheet's sky is painted once and stands still for as long as the sheet moves (`isSheetMoving`, `isHeld`), then goes on from there; rain and snow never stop. The preview is one more page behind those of the list (`pages`; the cards, dots and widgets go by `savedLocations`), so adding it changes nothing on screen. It has no dock, no swipe and no country above its name, and the buttons never freeze. Its forecast is not stored (`refresh(isStored = false)`) but stays in memory while it is recent, so looking again or adding costs no request.
  - **The same city** means the same name within the reach of a city of that population, so a suburb with its own name always can be added. Names in two scripts cannot be compared, nor can a place Android has no name for: then it is 5 km. Two saved cities go by the search's id first. An airport is only ever itself, and the Los Angeles that stands in before the phone is located counts for nothing.
- **Detail sheets** (`app/detail/`): `DetailSheetShell` is the frame, its look and its motion approved. A new sheet goes into it and never gets a frame of its own; the page of a `CityPreview` lies on it too. Build pages from `SectionTitle`, `DetailCard`, `ValueRow`, `OptionRow`, `Footnote` and `PixelDivider`, and charts with `PixelChart`. Axes come from `niceAxis` and `temperatureAxis`.
- **Moon** (`MoonDetailSheet.kt`, `MoonTimeline.kt`, `MoonAstronomy.kt`): surface and terminator turn together by the lunar axis of the shown moment minus the sky's lean (parallactic angle) of the present. The lean stays at now while the dial moves; both were measured on the iPhone. The main screen's card has the same tilt, calendar thumbnails always have lunar north up, and the night sky's moon doesn't tilt. The return button is on the left in the future and on the right in the past.
- **Map** (`app/map/`): own renderer for OpenFreeMap vector tiles and Open-Meteo grids, with its own morph from the card. The full map is drawn by a shader (`WeatherMapShader`) and its card on the main screen by `MapFilm` on the CPU, cell for cell alike: change one and you change the other.
  - **Opening view**: the window grows over bare ground. The dock reuses a complete opening view (`StageKey`), but only a plate with card labels can seed the card. Nearby pins have their own frame in `MapControlPart`; Reduce Motion builds everything at once. `nearMap` prepares pins just before they come into view. Reserve wave badge space in both layouts for the full playback, not per hour. A card keeps its picture until the next one is ready. Like on the iPhone, only rain starts to play by itself, on opening and on switching to it, and not under Reduce Motion.
  - **Snow twinkles** (`MapSnow`): flakes fade out and others fade in elsewhere, in stepped tones, each with its own phase and lifetime. Nothing drifts. A flake throws a faint glow on the four cells beside it, also across the edge of its block, and shines above white in HDR.
  - **Thunderstorms flash** (`MapFlash`, `LightningSchedule`): never a drawn bolt, only its light scattered by the precipitation around it, dithered, small and sparse, with a white spark of a few cells in the middle while the stroke is at its brightest. A place sees at most two strokes a second and no flash is ever larger than about 60 dp; keep it that way.
  - **The overlay stays while the map moves.** Under a finger, a fling or a flight the forecast on screen only travels along; the next one is read when the map rests, and never replaces a fuller one with gaps (`mayReplace`, `isWeatherReady`).
  - **Opening and closing must not miss a frame** (`MapMorph`). A page is many screens long, so it fades as one picture of what the screen shows (`fadesBehindMap`), and while it does, the sky behind its frost stands still and the scene is not kept as a texture (`isFading`). The controls are set up, and taken down, one per frame while the box is at rest. Under the open map the page stays there with no opacity, because making it anew costs more than keeping it.
  - **The ground is painted at one pixel per cell** and enlarged by an effect (`MapCells`). That effect runs again whenever the window's clip changes, so it has a texture around it while the window moves.
  - Snow and flashes run by the clock, playing or paused, cost nothing where the forecast has neither, and are off with Reduce Motion.
- **Widgets** (`app/widget/`): pictures that the launcher shows, in full-size pixels, because a launcher blurs whatever it enlarges.
  - **A placed widget never changes by itself.** The three forecast widgets of version 1.2 are drawn by `WidgetRenderer` and `PixelSkyPainter` as they were, pixel for pixel, as long as `WidgetSettings.look` is null, which is what a missing setting means. The wave badge of the medium one stays directly left of the weather icon. New looks are only ever a choice in the setup screen, or a widget of their own. Never rename, move or remove a provider, raise a minimum size, or change what `WidgetStore` has stored: that takes widgets off people's home screens (`WidgetManifestTest`, `WidgetStoreTest`).
  - **Everything else** goes through `WidgetPainter`, which knows nothing of Android: a `WidgetKind` and a `WidgetSubject` in, pixels out. Text and instruments are drawn first (`TileFace`, `MoonFace`, `WaveFace`, `ForecastFace`, `DetailsFace` on a `WidgetCanvas`), the ground behind them last (`WidgetGround`), because it keeps rain, stars and dither away from letters. A card of the app becomes a tile through `TileReader`, with the texts and units of the card.
  - **Sizes** come from the launcher, one picture for each. `TileLayout`: a round bead on one cell, a pill in one row, the square card, and the card with the coming hours beside it. The parts of a pill keep `ROW_GAP_DP` between them, measured from the end of the longest text.
  - **Looks**: Sky is closed. Glass is a dark, partly clear pane: Android gives a widget no picture of what is behind it, so it cannot blur or refract, and must not pretend to. A soft shade lies behind the words, or small ones are lost on a busy wallpaper; it goes away as the slider goes to clear. Tinted takes the wallpaper's colors from Android, which sees only alpha, so light goes into the front picture and shade into the back one.
  - **Skies, sea and Moon** are worked out on the CPU: `StillSky`, `StillSea` and `StillMoon` in `core/shaders`. The first and the last repeat a shader in Kotlin: change `PixelWeatherSkyShader` or the Moon's shader and they must follow.
  - **The sea is approved: correct it in place, never redraw it.** `SeaSurface` adds up wave trains by the forecast's height, `StillSea` lights them. It moves as a film of 80 small pictures (`WidgetFilm`) that the launcher turns over by itself, so the app never wakes for it. A film is made only when its `FilmStamp` changed: in `WidgetFilmWorker`, in `FilmReceiver` while somebody waits, or in the setup screen for its preview, from which the widget takes it over (`FilmShelf`); under Reduce Motion or with Moving Water off there is a still picture of the same sea.
  - **A widget moves in every size an upright screen may have** (`FilmSizes`). Launchers report several, some of them a few pixels apart, and take one by fractions of a dp: never guess which. Sizes that are nearly alike share a film: one sea is painted, and cut off and encoded for each, with corners of its own (`cutRight`, `cutBottom`), never scaled. Screens that really differ have a film each, at most three films and four sizes. Sideways stands still on a phone.
  - **A film is long work for a phone**: in the background Android gives it two slow cores, and stops it when the phone is warm. So it can stop at any picture and go on from there (`WidgetStudio.Making`), and stops as soon as its worker is told to. At Pixel Size 1x a film took a Snapdragon 845 85 seconds at first; what depends only on the distance is worked out once (`StillSea.Looks`), and all that is known of a place on the water lies side by side in memory. Measure on a phone, never on an emulator, and compare the pictures bit for bit.
  - **A film outlives the process** (`FilmArchive`): Android empties every widget when the phone starts and when the app is updated, and often ends the app right after. So each finished film is a file in the cache, where everything belongs that can be made again and may be purged at any moment, and the first thing a new process does is to hand it over, before anything is painted (`Widgets.emptied`). A broken or foreign file counts as none, the file goes with its widget, and all of them have an upper limit in size. Pictures of a film in the making are kept too (`FilmPart`), so the next process goes on from there.
    - **What a film shows is a number** (`FilmStamp.numberOf`), made from the text of the values and never from `hashCode` of an enum, which is another one in every process. An update of the app keeps the films, so raise `WidgetFilm.EDITION` whenever the sea, the sky or the words of a film are painted differently; a test on the sum of its pictures says when.
    - **Old water, new words**: where the figures of a stored film are no longer true, its water goes on and the words are painted anew over it (`FilmPlan.OLD_WATER`), until the new film is there.
  - **"Processing…" is for a widget that should move and has no film to show** (`FilmPlan.SIGN`, `WidgetSign`), whatever the reason: just set up, resized, or its file lost. It never stands still without a word. A widget that has a film says nothing: with new weather or light the old one goes on. The sign goes away with the film, or when that cannot be made. Otherwise the launcher takes it away by itself after `widget_sign_ms`, two minutes, so that it cannot stay for good; as long as somebody really works on the film, the sign is renewed before that (`keepSign`). In the setup screen the check mark turns into the spinner and the preview dims, and the screen closes once the widget moves.
  - **Whoever waits gets the fast cores** (`FilmReceiver`): in the background a Snapdragon 845 needs 2.6 seconds for a single still picture. The app sends itself an urgent message, which gives it the fast ones, and after three seconds another one for the rest, since others may be waiting behind it. A finger that resizes sends size after size, so the work asks before each picture whether the size is still the same. What nobody waits for stays in `WidgetFilmWorker`, which also finishes what an urgent message could not, because the app was ended. The last few films stay in memory (`FilmShelf`), so going back to a size is instant. Nothing may wait for a film while it holds the lock of `Widgets`.
  - **Data**: only what is stored, and no request beyond the app's own rules (`Widgets.needsFetch`): one per city, not per widget, every half hour, none if the app has asked lately, and none while a refusal holds (`RefreshGate`, shared with the app). Waves among other things are left out where there are none; a widget of nothing but waves says so and lets the user choose another city.
  - **Newer Android** only behind a check of the version, never of the phone: from 15 on the picker shows the user's own city (`WidgetPickerPreviews`), before it the pictures in `drawable-nodpi`. `WidgetPreview` makes those: run it again when a look changes.
  - **Look at a change offline first**: with `WIDGET_PREVIEW_OUT` set, `WidgetPreview` draws every widget at every size on several wallpapers.
- **Display Lab** is for development. Release builds hide it, unless built with `-PdisplayLab=true` to measure speed (`HAS_DISPLAY_LAB`).

## Arranging the cards

Holding a card picks it up, and from then on all cards can be moved, and resized by the grip at their corner, until the check mark in the dock, a tap beside the cards or Back. "Arrange Cards" at the foot of the page starts the same without a card in hand. One order for all cities is kept in `AppPreferences.cardLayout`.

- **Two columns of squares.** Sizes are 1x1, 2x1 and 2x2 (`CardSize`). The hourly card, the 10-day card and the map keep their one full-width form and height, and are only moved. So is the empty place of the Wave Height card, whose size is kept for when the card is back (`PageContent.asShown`, `toStore`). Air Quality keeps its own height when it is wide. Header, report, link to the map app and credits never move.
- **The stored order is the truth, and rows follow from it** (`CardGrid.kt`): each card takes the next free place, and a small one whose neighbor would be a wide card is joined by the next small one, so a hole is left only by an odd number of small cards. Cards this version does not know are kept but not shown, new ones come in at their standard place, and a card without data keeps its place in the order.
- **What moves where** (`CardProposals.kt`) is a pure function of the rows as they were when the finger came down, never of the last proposal, so a card carried around and brought back leaves everything as it was. Of all ways to fill the rows, it takes the one with the least sum of the squared ways of the others. A proposal stays until another one is nearer by 0.12 of a square, a size until another one is nearer by 0.14, and the size at the start counts as 0.34 further away, so a card that grows takes its neighbor's place after some 40% of the way.
- **How they move** (`CardMotion.kt` has every number): each card has springs for its left, top, width and height, and a new goal never costs it its speed. Neighbors start 18 ms later for every square between them and the hand, and a little slower. Beside the hand a card first gives way at the side that is pressed, and gets a little wider in the other direction. A card in hand throws a stepped shadow, follows the finger exactly and stretches elastically past its largest size.
- **At rest it costs nothing.** `CardBoardLayout` is a plain layout until something moves. Then `CardBoard.isLive`: one frame loop, places read only in layers, nothing composed, measured or drawn into a bitmap for a step. A card that changes size is laid out once with room for all it can become. What it is laid out as comes from the composition (`CardForm`), and cards settle inside a frame's callback: a size that layout sees before the content is composed for it has crashed.
- **What is in view stays.** When cards come or go above the window, such as the wave card's place, the page scrolls by as much in the same frame (`keepInView`).
- **The glass itself stretches.** `GlassCardFrame` hands place and size to the card's own shader, clip, light and frost, and to whatever goes by a card's bounds, such as rain and the water on the glass. Never scale a card or a picture of one.
- **Content is never squashed.** The small card stays in the upper left corner at every size. What a size adds is a `CardFace` beside it, below it or growing with the glass, laid out once for its size, which only fades and slides a little (`CardFaces.shown`). A larger size must earn its room with real data (`NextHours`, `CardChart`), and leaves out what the forecast lacks.
- **Touches.** `arrangesCards` sees every touch first and takes it only once it is a hold. A control on a card that is held or dragged itself needs `keepsTouches`. The grips keep Android's gesture for Back away (`systemGestureExclusion`), or a card pulled in from the edge of the screen would end the arranging.
- **Without a drag**, `arrangedByActions` on a card's title gives screen readers "move up", "move down" and the sizes, and says the result. Under Reduce Motion cards fade out and in again at their new place.

## Data and wording

- **Never show invented data.** A missing value is "--" or an honest empty state, and cached or demo data is labelled as such.
- **A stored forecast is read for the present** (`ForecastNow.kt`, `readAt`), by the app and the widgets alike, so nothing on screen reads a fetched snapshot directly. All downloaded hours are stored, and `readAt` hands on the next `SHOWN_HOURS`. Past hours and days drop out; current conditions older than `CURRENT_VALID_MS` come from that hour of the forecast, and what the hourly forecast lacks is null and shows "--". The app moves on at each return and on the hour (`PresentForecast.kt`), between swipes and without any request.
- **Weather is asked for by age** (`RefreshPolicy.kt`, `KeepForecastsFresh.kt`): at launch, at each return and while the app is in front, only cities whose forecast is older than `REFRESH_AGE_MS` (15 minutes), moved, missing or saved by a version that kept less of each hour, the visible one first. `RefreshGate` holds back after a failure (`namedWaitMs`: the server's `Retry-After`, else until the hourly or daily limit starts anew, the daily one at 00:00 UTC; else a growing wait), so nothing retries in a loop; that wait is stored (`RequestHold.kt`), so restarting the app does not ask again either. What the user asks for (the dock button, a new city) always goes out and never asks the gate.
- **How hard it rains** is mm of water an hour, snow as water too, everywhere behind the parser. Open-Meteo's current `precipitation` is the sum of the last `interval` (15 minutes) and `snowfall` is cm of snow; `OpenMeteoCurrentDto.precipMmPerHour` turns both into that. `FallRate` is the one curve between the millimeters and the sky's share of 0 to 1, both ways and logarithmic: half is weather of medium strength (2.5 mm of rain, 1 mm of snow), which the look is tuned at. Never compare a rate with a limit of your own to call it light or heavy.
- Every measurement goes through `UnitFormat` and follows the user's units. For differences use `tempDifference` and `precipDifference`, so they match the rounded figures on screen.
- Clock times follow the phone's 12/24-hour setting and the city's time zone.
- Lightning on the map is shown only where and when the hourly forecast's `weather_code` is a thunderstorm (95 to 99) and there is precipitation to light up. A place without a code has no storm.
- Open-Meteo counts a map point as one call only up to ten variables, where a variable counts once per model asked for. The hourly map request has six; the 15-minute one has two for four models and no room for a third.
- **Wave height** (`MarineForecast.kt`, `MarineRequests.kt`, `WaveHeightCard.kt`, `WaveScreen.kt`): Open-Meteo Marine supplies the hourly significant wave height, from a sea cell within 30 km or not at all.
  - **Age only says when to ask again**: after three hours, or a day for a place without a sea. Stored hours are shown, also offline, for as long as they cover the moment and belong to the place (`isFor`: within 5 km of where they were asked for, and on the same side of the 30 km limit). Past them there is nothing. A failed or held request takes nothing away; a place that has moved loses its old coast at once.
  - **The card is in every city, or only where there are waves**: the user decides by its switch, which stands on it while the cards are arranged, and only in a city without a sea, since by the sea it would seem to do nothing (`CardLayout.keepsWaves`). On, the default, no card changes its place from one city to the next: without a reading for the present hour (`coversHour`) the card shows "--" and says why (`WaveCardState`). Off, it is there only with a reading, comes back by itself to its place in the user's order, and leaves no gap; while the cards are arranged a dashed place stands for it, with the same switch, or with the reason where a coast has no reading just now. What is in the card is a setting and no part of the layout (see Water in the wave card). Inside the sheet, an hour the forecast lacks is a gap in the chart and "--" in its row.
  - **The weather never waits for the marine server.** It is shown and stored first, and `refreshWaves` adds the waves when they come, after `awaitRest`. The app and the widgets both write, so whoever stores one keeps the newer of the other (`withNewestWaves`).
  - **Holds** follow `RefreshGate`, in a gate of their own: only what the server answered outlives a restart, a request without an answer holds back its own city alone, and what the user asks for always goes out.
  - **Shown** through `UnitFormat`: feet where distances are in miles, else meters, with axes round in that unit. `isCoastal`, never the present hour, decides whether a map leaves room for a badge. Map pins use the playback hour; cards and widgets use the present one. In a widget the high and low, the status and a location warning come before the badge, which is left out where it does not fit.
  - **The sheet** goes through `HourlyScreen` with five local dates of marine samples. In fractional zones clip the UTC intervals at midnight; `ChartBars` uses the same edges for drawing, scrubbing and haptics, and every bar keeps at least one column.
  - **Icons**: `wave` follows the tint, for headers; `wave_blue` is for badges. Widgets draw the same `WaveIconGrid` and `WaveIconPalette`.
- Sources are Open-Meteo (weather, marine, air quality, archive, geocoding), SunCalc and OpenFreeMap. Keep their credits visible, and go through the repositories in `core/data`, which cache and respect Open-Meteo's free quota. Don't add requests per frame, per card or per recomposition.
- Explanations are short, plain and our own.
- **Credit and tell.** A new dependency, font or data source also goes on the Licenses & Credits page (`app/detail/Notices.kt`, license texts in `res/raw`; `NoticesTest` holds the release's libraries and the fonts against it). Anything new that leaves the phone goes into the privacy policy (`docs/privacy/index.html`, linked from Settings and served by GitHub Pages), with a new date on it.

## Languages

- **All user-visible text lives in one place:** `app/src/main/res/values/strings.xml` for English (including `<plurals>` and widget strings), grouped by screen with comments, and `app/src/main/res/values-<lang>/strings.xml` for each translation (such as `values-uk/strings.xml`). No other module defines string resources: `core/model` and `core/data` return enums or values and `app/` turns them into text.
- **Never put user-visible text in Kotlin** (the developer-only `DisplayLab.kt` is the only exception). Read strings through `stringResource` / `pluralStringResource` in Compose and `AppStrings` / `Context.getString` elsewhere, and never resolve resources per frame inside draw code.
- **No language branches or custom translation tables:** never write `if (language == "uk")`. Dates, months, weekdays and numbers come from the locale of the texts, `AppStrings.locale` (`java.time`, `LocalizedDates.kt`), and names of places from `ShownLanguage`; never from `Locale.getDefault()`, which mixes two languages on a phone in a third one; network, disk and shader formatting stay `Locale.US` / `Locale.ROOT`.
- **Adding a language** means adding one `app/src/main/res/values-<lang>/strings.xml` file with all keys, placeholders and required plural forms. AGP's `generateLocaleConfig = true` (with `app/src/main/res/resources.properties`) exposes it in Android's per-app language picker automatically. `python3 tools/check_translation.py values-<lang>` finds missing keys, broken placeholders and plural forms, and names texts that are much longer than the English.
- **The order of things is part of the text:** dates (`date_*`), a percentage (`percent`, with `AppStrings.percent`) and two sentences of one paragraph (`sentence_after_sentence`) have patterns of their own in `strings.xml`. Never join texts, or a number and "%", in Kotlin. Don't break lines at spaces alone: Chinese and Japanese have none.
- **Narrow places:** the column of day names (`today_short`), the hourly strip, card titles and the notes of the square cards set a text smaller where it does not fit (`fittedTo`). Use that for new ones too.
- **Pixel font glyphs:** text drawn in DotGothic16 needs its letters in `core/designsystem/src/main/res/font/dotgothic16_regular.ttf` (made by `tools/extend_dotgothic16.py` from the original font and GNU Unifont: Cyrillic at Latin width, Latin letters with marks, Korean, simplified Chinese). A test fails when a text uses a letter it lacks, small or capital. Map area labels fall back from Silkscreen to DotGothic16 when a glyph is missing.
- **Checks** (`LocalizationResourcesTest.kt`): one test compares every `values-*/strings.xml` against English (same keys, same placeholders, complete plural forms), and a second fails if Kotlin files in `app/` pass literal English strings to UI text calls. Android trims texts: write a space at either end as `\u0020`, which a third test checks.

## Settings every new element must respect

Read `LocalAccessibilityStyle`:

- `reduceMotion` (also on when Android's animations are off): no large moves, a plain fade instead. Rain and snow don't lean, and no motion sensor listens. No water lands on the glass, and Compass Effects do nothing.
- `reduceTransparency`: near-opaque glass without refraction.
- `increaseContrast`: brighter secondary text and visible edges.

**Location** is the first row of Settings. Its switch is greyed out only when Android no longer asks; the note below then names the way through Android's settings, in Android's own words for each language, and its button opens Spark's page there. A location that is off for the whole phone is another note, and greys out nothing.

**Vibrations** (Settings, on by default) silences everything that can be felt. It sets `isHapticFeedbackEnabled` of the window's view (`ObeyVibrations`), so `performHapticFeedback` follows by itself. Whatever uses the `Vibrator` directly must ask `view.isHapticFeedbackEnabled` first, and send its effects with `USAGE_TOUCH` so that Android's own switch counts too.

Also give controls a content description, a role and a 48 dp touch target. HDR is experimental and off by default: only light sources, their light in glass and in the water of the wave card, touched glass, and on the map the middle of a flash and the brightest snowflakes may go above white. SDR must look exactly the same as without it. Both its switch and HDR Intensity (`HdrIntensity`, shown while HDR is on) are in Settings > Immersive Effects. The slider ends where the faintest light (`FAINTEST_HEADROOM`) takes all the display can give by the highest ratio Android reports (`hdrIntensityEnd`), but never below 100% or above 300%, which is also its end where Android does not tell. The intensity multiplies only what is above white: 100% is the tuned look, so tune at 100%, and pass every new HDR brightness through `LightLevel.atIntensity` or `LightLevel.shown` with `HdrLight.intensity`.

A layer holds only the room the display had when its texture was made, and Android drops the texture of whatever is not drawn. So `HeadroomTracker` is told when room is given back (`reset`) and when the sky comes back into view (`onLayersMade`), and remakes the layers for more; otherwise light is cut off at white and the sun loses its dither.

**Never add workarounds for a specific device.** Use capabilities that Android reports.

## Performance

The target is a smooth 60 fps on a Snapdragon 845, a 2018 phone, and more where the screen allows.

- **Optimise without changing the look.** Never simplify the sky, clouds, glass or blur, or freeze refraction, to gain frames.
- Read fast-changing state in draw or layer lambdas, not in composition. Don't allocate per frame.
- A frame loop that follows the finger reads the finger anew in every frame, and is never restarted by it (no `collectLatest` or effect keyed on the position). A new loop spends its first frame on setting its clock, so under a finger that moves in every frame nothing moves at all, although no frame is late (`GlassSwitchMotion.follow`).
- Shaders run at virtual pixel resolution and are then enlarged with nearest-neighbour. Elements at rest must cost nothing.
- Prefer one shared blur or offscreen layer to several.
- The renderer keeps about ten screens' worth of textures and drops the rest, to upload or make them anew in the next frame. A trace then shows the same `Texture upload` in every frame. Large pictures that are drawn all the time go into a `HARDWARE` bitmap, which is not counted, and a layer nobody sees gets no texture.
- **A start is judged on a fresh install.** Until Android compiles an app, days later perhaps, its code is interpreted and several times slower, and in a debug build it always is. So nothing composes more than a few cards' worth in one frame, and nothing that can wait shares a frame with something else. Look at a start in a Perfetto trace, on a release build installed but not compiled.
- Whatever shaders the first seconds need are drawn in the first frame, under the splash screen: one that is new to the second frame stops it for as long as it compiles.
- Debug builds are slow. Measure a release build (it needs signing before you can install it), compiled first with `adb shell cmd package compile -m speed -f com.sparkweather.app`, using `adb shell dumpsys gfxinfo com.sparkweather.app`. Compare old and new alternately, because phones slow down as they warm up.

## Code

```text
app/                 screens, cards, detail sheets, map, widgets
core/model/          plain models, units, preferences
core/data/           network, caches, astronomy, location
core/designsystem/   theme, fonts, icons
core/shaders/        sky, moon, precipitation, Liquid Glass
```

- Match the code around you: small focused files, `internal` by default, named constants with the reason for their value, short comments that explain why.
- Keep arithmetic (layout, springs, formatting) in plain functions with unit tests beside the module.
- "Sunset" in the code means the weather event. `PixelWeather*` class names describe the art style and stay.
- Avoid new dependencies.

### Build and test

Needs JDK 21 and the Android SDK. In a new worktree, copy the git-ignored `local.properties` first.

```bash
./gradlew --parallel :app:assembleDebug testDebugUnitTest
```

For a phone that somebody uses, make the fast build, with the Display Lab and signed with your debug key, so it goes over a debug build and keeps its data:

```bash
./gradlew :app:assembleRelease -PdisplayLab=true
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell cmd package compile -m speed -f com.sparkweather.app
```

The APK for GitHub is built with `./gradlew :app:assembleRelease -PreleaseKey=<properties file>`: signed with the release key, which never enters the repository, and without the Display Lab. Raise `versionCode` each time. It cannot go over a build signed with a debug key. To put the Display Lab on a phone that has the published app, and keep its data, give both `-PdisplayLab=true` and `-PreleaseKey`; never publish that one.

Releases go through R8, which shrinks and optimises but renames nothing (`app/proguard-rules.pro`). Code that is found by its name at run time needs a rule there, and a look at the release build.

The build and test command must finish with no Kotlin warnings and all tests passing. `LiveEndpointsTest` is skipped unless `LIVE_OPEN_METEO` is set, as it uses real quota.

### Before you call it done

1. Build and unit tests pass.
2. You have seen it on a real phone, in motion where it moves: the glass needs a GPU, and layout previews don't show it.
3. A picture beside the iPhone's shows the same layout.
4. You checked a bright and a dark sky, and both typography modes if there is text. For a new control, also Reduce Motion, Reduce Transparency and Increase Contrast.
5. The selector bubble still looks the same if you touched shared glass.
6. You say plainly what you did not check.

### Testing on someone's phone

- It may be a personal phone. Touch only Spark. Before each tap, check that Spark is in front and no notification covers it.
- Force-stop Spark when you finish; its animated sky heats the phone.
- If several agents share a phone, only one may use it at a time, because every branch installs the same package. Each phone has a lock: a folder outside the repository that all agents agree on, for example `~/.spark-phones/<phone>.lock`.
  - **Take it** before installing: `mkdir <lock>`, which works for only one agent even if two try at once. Then write your task into `<lock>/owner`.
  - **If it exists**, someone else has the phone. Do other work, or wait in the background until `mkdir` succeeds.
  - **Hold it** for one short session, about five minutes. Before every install, launch, tap or force-stop, cleanup scripts included, check that `owner` still names you.
  - **Give it back:** force-stop Spark, close your device session, then delete the folder.
  - Never delete someone else's lock. If one is older than 20 minutes, report it.
- Stop only processes you started, by process ID. Never use `pkill` or `killall`.

### Git

- Work on a branch or worktree. Merge into `main` only finished work that builds and passes its tests.
- Commit subjects say what changed for the user, in plain words, such as "City list temperature at the iPhone's 38 pt height".
- The repository is public. Keep personal data, device identifiers, local paths, and Apple's screenshots and recordings out of it. That includes where a contributor lives: use Los Angeles or another large city in defaults, tests and screenshots, and check that "My Location" doesn't show in pictures you commit.
