# Racebox Parser

An Android application for parsing data from a Racebox Mini device and serving it to a web overlay for streaming.

## Features

- Connect to Racebox Mini via Bluetooth
- Parse speed and G-force data
- Serve data via a local HTTP server
- Web-based overlay with speed display and G-force visualization
- Background service for continuous operation

## Requirements

- Android device with Bluetooth support
- Racebox Mini device
- Android 7.0 (API level 24) or higher

## Setup

1. Pair your Racebox Mini with your Android device in the Bluetooth settings
2. Install and launch the Racebox Parser app
3. Tap "Scan for Devices" to find your Racebox Mini
4. Select your Racebox Mini from the list
5. Tap "Start Service" to begin parsing data
6. Use the displayed server URL in your streaming software's browser source

## Integration with Streaming Software

1. Add a browser source in your streaming software
2. Set the URL to the one displayed in the app (e.g., http://localhost:8080)
3. Set the width and height to match your overlay needs
4. The overlay will automatically display speed and G-force data

## Development

This project uses:
- Kotlin for Android development
- Bluetooth Classic API for device communication
- NanoHTTPD for the embedded HTTP server
- Canvas-based JavaScript for the G-force wheel visualization

## Customization

The web overlay can be customized by modifying the HTML/CSS/JavaScript in the `HttpServer.kt` file.

## License

This project is licensed under the MIT License - see the LICENSE file for details.

## Acknowledgments

- Racebox Mini for providing the telemetry data
- NanoHTTPD for the lightweight HTTP server implementation
