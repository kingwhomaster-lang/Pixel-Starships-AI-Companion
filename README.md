# Pixel Starships AI Companion

Android companion prototype for reviewing AI rules, comparing crew candidates in a local approximate simulator, keeping battle outcomes on-device, and optionally parsing screenshots with on-device Tesseract OCR.

## What works in this prototype

- Checks AI commands written one per line as `condition_id -> action_id`; labels a small known subset, flags repeated conditions, and checks documented research gates.
- Loads an offline room-catalog snapshot, with filters and detail views; refreshes from the PixyShip rooms API when online and caches the latest response on-device.
- Provides a personal ship-layout editor: choose a known hull when available, place rooms from the catalog, drag rooms to rearrange them, and save named layouts in separate local profiles. Placement is checked against known hull masks, grid bounds, and other rooms.
- Includes an offline catalog of 519 character records for search, rarity/team filters, details and favorites; it does not download character data at runtime.
- Saves win/loss and recommendation rating locally in Android app preferences.
- Compares all two-person combinations from up to 12 user-entered crew candidates (`Name=rating`) using 500 repeatable trials per combination.
- Room catalog can compare two explicitly selected filtered rooms side by side.
- Adjusts the model's ranking using recorded outcomes and ratings for the same crew pair; the app shows how many personal battles influenced each estimate.
- Offers screenshot selection for local Tesseract4Android OCR, comparing normal, enlarged sparse-text, and contrast-thresholded passes. Extracted JSON is editable; it recognizes supported AI command pairs, rated crew, and battle results, but does not rebuild ship-room layouts. Low-confidence or unstructured results are clearly marked for manual review. The original image is not saved and is never uploaded.

The simulator currently uses a generic, configurable rating model. It is not a reproduction of Pixel Starships combat mechanics, and its percentages must not be interpreted as real win probabilities. Rule diagnostics recognize only the bundled condition/action subset, flag repeated commands, and check its recorded research gates; they do not simulate the game's full AI semantics.

The bundled AI condition/action reference and room snapshot are offline aids, not an authoritative or guaranteed complete game database. Their sources and limitations are documented in [`docs/ai-catalog-sources.md`](docs/ai-catalog-sources.md) and [`docs/room-catalog-sources.md`](docs/room-catalog-sources.md).

The builder has its own interface and does not copy Pixel Prestige's code or graphics. Hull shapes and room dimensions are only enforced when the data source provides them; otherwise the editor clearly uses a free rectangular grid and a default room footprint. Layouts are planning notes stored in private app storage, not game imports or exports.

## Build the Android app

The easiest way to get the APK is GitHub Actions:

1. Open the **Actions** tab in GitHub.
2. Choose **Build Android APK**.
3. Select **Run workflow**.
4. Download `pixel-starships-companion-debug` from the completed run.

The workflow installs Java 17 and Android SDK 35 automatically and does not require an Android Studio installation.

For a local build, open the project in Android Studio with Android SDK 35, JDK 17 and Android Gradle Plugin 8.7.3 installed, then run `Build > Build APK(s)`. The generated APK is in `app/build/outputs/apk/debug/app-debug.apk`.


## Run local checks

```sh
mkdir -p /tmp/pixelstarships-core-test
javac -d /tmp/pixelstarships-core-test \
  $(find core/src/main/java core/src/test/java -name '*.java')
java -cp /tmp/pixelstarships-core-test \
  com.blacklotos0.pixelstarships.core.CoreSelfTest

cd service
python3 -m unittest -v
```
