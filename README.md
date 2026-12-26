# ZeroFG Android

Android app (Kotlin, Jetpack Compose Material 3) for frame generation using the upstream ZeroFG Vulkan engine.

- Languages: English and Indonesian (or follow the system).
- Overlay panel: multiplier, presets, source FPS, resolution, engine, and panel options, applied while running.
- Imported drivers: AdrenoTools `.zip` or arm64 `.so`. Mali needs a kbase PanVK build; Turnip is for Adreno only.
- Requires Android 10+ and a Vulkan 1.3 driver with `synchronization2` and `shaderStorageImageExtendedFormats`.

## Build

The **APK** GitHub Actions workflow runs the tests and builds the debug APK. With the `KEYSTORE_BASE64` and `KEYSTORE_PASSWORD` repository secrets set (key alias `zerofg`), it also builds a signed release APK. Native dependencies are downloaded by CMake.

## Contributing

Issues and pull requests are welcome. Contributions are accepted under the MIT license.

## Licenses

See `NOTICE` and `LICENSE`. Upstream engine: https://github.com/ZeroFGLabs/ZeroFG (v1.3.0).
