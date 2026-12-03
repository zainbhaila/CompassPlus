# Compass+

Compass+ is a standalone Wear OS compass app built with Jetpack Compose Material 3 (Wear OS 5 / API 34+). It provides live magnetic or true-north heading alongside optional barometric pressure, altitude, and GPS coordinate readouts.

## Controls

- **Compass Dial**: Shows the current heading in degrees and optional curved border complications (time, coordinates, pressure, and altitude).
- **Scrolling & Watch Crown**: Swipe vertically or rotate the watch crown to snap between the full-screen dial, the action buttons (**Bearing lock**, **Calibrate**, **Settings**), and the sensor cards (**Barometer**, **Altimeter**, **Coordinates**). Swipe from the left edge to navigate back.
- **Bearing Lock**: Opens a rotary-scrollable `0°–359°` picker defaulting to your current heading, with the option to tap the selected bearing or edit button (`✎`) to enter `0°–360°` via keyboard. Tap the check button to lock the target bearing—displaying a turn arc and shortest-turn offset on the dial—or tap the clear (`✕`) button to remove an active lock.
- **Calibrate**: Displays live compass sensor accuracy and magnetic field strength (`µT`) with figure-eight calibration guidance.

## Settings

- **Show barometer & altitude**: Enables pressure and altitude cards/readings. Altitude uses sea-level (MSL) GPS altitude when available and falls back to barometric altitude.
- **Show coordinates**: Enables GPS coordinate and horizontal accuracy display.
- **Show time**: Shows or hides the clock on the compass dial.
- **Border complications**: Shows or hides curved coordinates, pressure, and altitude along the dial bezel.
- **Imperial units**: Switches altitude and accuracy units between feet (`ft`) and meters (`m`).
- **Magnetic north**: Uses magnetic north when on, or GPS-derived geomagnetic declination for true north when off (automatically clearing any active bearing lock when switched).
- **Pressure unit**: Chooses between `inHg`, `hPa`, `mmHg`, and `psi`.
- **Coordinate format**: Chooses between Decimal Degrees (`DD`), Degrees/Minutes/Seconds (`DMS`), and Universal Transverse Mercator (`UTM`).

## Basic Architecture

Compass+ is a single-module (`:app`) Kotlin application using Jetpack Compose for Wear OS Material 3 and Navigation 3:

- **`presentation/`**: `MainActivity` (permissions, preferences, ambient mode setup), `CompassApp` (Navigation 3 back stack and sensor/location lifecycle), `CompassFace` (custom `Canvas` dial and curved bezel complications), `CompassScreens` (UI state, Material 3 screens, and bearing picker), `CompassScroll` (section-snapping touch and rotary scroll behavior), and `theme/`.
- **`sensors/`**: `CompassSensors` reads `TYPE_ROTATION_VECTOR` (falling back to gravity/accelerometer + magnetometer when needed), compensates for flat vs. upright wrist tilt, and smooths `TYPE_PRESSURE` readings.
- **`location/`**: `ForegroundLocation` manages foreground `LocationManager` requests—using a single balanced-power/cached fix when only true-north declination is needed, and continuous updates with async `AltitudeConverter` MSL correction when coordinates or altitude are active.
- **`data/`**: `CompassPreferences` models user settings, pressure units, and coordinate formats backed by `SharedPreferences`.
- **`math/`**: `CompassMath` handles bearing normalization, shortest-turn deltas, unit conversions, and `DD`/`DMS`/`UTM` coordinate formatting (using Proj4J for WGS84 UTM projections).

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
