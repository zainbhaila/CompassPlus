# Compass+

Compass+ is a standalone Wear OS compass app built with Jetpack Compose Material 3 (Wear OS 5 / API 34+). It provides live magnetic or true-north heading alongside optional barometric pressure, altitude, GPS coordinates, pitch/roll, and magnetic declination.

## Controls

- **Compass Dial**: Shows the current heading in degrees, an optional clock, and four configurable curved border slots.
- **Scrolling & Watch Crown**: Swipe vertically or rotate the watch crown to snap between the full-screen dial, the action buttons (**Bearing lock**, **Calibrate**, **Settings**), and the enabled sensor cards. Swipe from the left edge to navigate back.
- **Bearing Lock**: Opens a rotary-scrollable `0°–359°` picker defaulting to your current heading, with the option to tap the selected bearing or edit button (`✎`) to enter `0°–360°` via keyboard. Tap the check button to lock the target bearing—displaying a turn arc and shortest-turn offset on the dial—or tap the clear (`✕`) button to remove an active lock.
- **Calibrate**: Displays live compass sensor accuracy and magnetic field strength (`µT`) with figure-eight calibration guidance.

## Settings

- **Cards**: Independently show or hide Barometer, Altimeter, Coordinates, Inclinometer (pitch and roll), and Declination. Cards show each reading to a fixed number of decimals, padded so the precision is visible. Tap the inclinometer card to zero it against the current angle, measuring slope relative to whatever you called level, and tap again to return to absolute angles; the bezel slot follows the same reference. The altimeter prefers sea-level (MSL) GPS altitude and falls back to altitude estimated from pressure. Declination works in either north mode and uses the existing location permission.
- **Complications**: Assign any of the four bezel slots independently of the cards. Choose None, Latitude, Longitude, Declination (`Δ`), Pitch / roll, Barometric pressure, or altitude from both sources (GPS with pressure fallback), GPS only, or pressure only. Bezel readings are rounded to fit; with UTM selected, Latitude and Longitude show the easting (with zone) and northing, respectively.
- **Show time**: Shows or hides the clock on the compass dial.
- **Imperial units**: Switches altitude and accuracy units between feet (`ft`) and meters (`m`).
- **Magnetic north**: Uses magnetic north when on, or GPS-derived geomagnetic declination for true north when off (automatically clearing any active bearing lock when switched).
- **Pressure unit**: Chooses between `inHg`, `hPa`, `mmHg`, and `psi`.
- **Coordinate format**: Chooses between Decimal Degrees (`DD`), Degrees/Minutes/Seconds (`DMS`), and Universal Transverse Mercator (`UTM`).

## Basic Architecture

Compass+ is a single-module (`:app`) Kotlin application using Jetpack Compose for Wear OS Material 3 and Navigation 3:

- **`presentation/`**: `MainActivity` (permissions, preferences, ambient mode setup), `CompassApp` (Navigation 3 back stack and sensor/location lifecycle), `CompassFace` (custom `Canvas` dial and curved bezel complications), `CompassScreens` (UI state, Material 3 screens, and bearing picker), `CompassScroll` (section-snapping touch and rotary scroll behavior), and `theme/`.
- **`sensors/`**: `CompassSensors` reads `TYPE_ROTATION_VECTOR` (falling back to gravity/accelerometer + magnetometer when needed), compensates for flat vs. upright wrist tilt, and smooths `TYPE_PRESSURE` readings.
- **`location/`**: `ForegroundLocation` manages foreground `LocationManager` requests—using a single balanced-power/cached fix when only declination is needed, and continuous updates with async `AltitudeConverter` MSL correction when coordinates or GPS altitude are active.
- **`data/`**: `CompassPreferences` models user settings, pressure units, and coordinate formats backed by `SharedPreferences`.
- **`math/`**: `CompassMath` handles bearing normalization, shortest-turn deltas, unit conversions, and `DD`/`DMS`/`UTM` coordinate formatting (using Proj4J for WGS84 UTM projections).

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
