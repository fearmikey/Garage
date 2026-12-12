# Vectura Garage

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![Version](https://img.shields.io/badge/Version-1.5.1-blue.svg)](CHANGELOG.md)
[![Android Min SDK](https://img.shields.io/badge/Min%20SDK-29-brightgreen.svg)](https://developer.android.com/about/versions/10)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-purple.svg?logo=kotlin)](https://kotlinlang.org/)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-4285F4.svg?logo=android)](https://developer.android.com/jetpack/compose)

**Vectura Garage** is a modern, privacy-focused, comprehensive vehicle management application for Android. Built using Clean Architecture and Jetpack Compose, Vectura Garage enables vehicle owners to track maintenance schedules, monitor fuel efficiency, analyze cost of ownership, check safety recalls, and maintain detailed service records for all their vehicles in one centralized hub.

---

## Table of Contents

- [Features](#features)
- [100% FOSS & F-Droid First](#100-foss--f-droid-first)
- [How Vectura Garage Works](#how-vectura-garage-works)
- [Technical Stack & Architecture](#technical-stack--architecture)
- [Project Structure](#project-structure)
- [Getting Started](#getting-started)
- [Building & Testing](#building--testing)
- [Changelog](#changelog)
- [License](#license)

---

## 100% FOSS & F-Droid First

Vectura Garage is strictly **Free and Open Source Software (FOSS)** built for distribution on F-Droid and open-source app repositories:
* **Zero Google Play Services:** No `com.google.android.gms` dependencies.
* **Zero Ads or Analytics:** No AdMob, tracking, or proprietary telemetry.
* **100% Open Source:** Built exclusively with Android Jetpack, Kotlin, and permissively licensed open-source libraries.

---

## Features

### Vehicle Management & VIN Lookup
* **Comprehensive Garage Profiles:** Maintain complete specs for every vehicle in your fleet—including make, model, year, trim, license plate, VIN, fuel type, custom vehicle images, initial mileage, and purchase status (new/used). Current mileage is derived automatically from your logs (see [How Vectura Garage Works](#how-vectura-garage-works)).
* **NHTSA VIN Decoder & Barcode Scanner:** Automatically populate vehicle specifications using official NHTSA web service integrations or scan VIN barcodes directly with the camera.
* **Customizable Dashboard:** Personalize your fleet overview by toggling the visibility of fuel trend graphs and aggregate fleet metrics.

### Service & Maintenance Tracking
* **Detailed Service Logs:** Log maintenance activities with date, mileage, service cost, category, service provider, and notes.
* **Maintenance Timeline:** Visual chronological history of all past and scheduled service events per vehicle.
* **Intelligent Maintenance Engine:** Smart recommendations based on current mileage, vehicle age, and custom usage rules.
* **Document Expiration Alerts:** Track vehicle registration and insurance renewal dates with proactive expiration notifications.
* **Custom Maintenance Rules:** Create personalized service rules and interval thresholds tailored to specific vehicle requirements.
* **Automated Notifications:** Background workers powered by **WorkManager** deliver timely reminders for upcoming and overdue maintenance.

### Fuel & EV Charging Logging
* **Fuel Fill-Up Logs:** Record odometer readings, fuel amounts, price per unit, and total cost during fill-ups.
* **EV Charging Calculator & History:** Complete support for electric vehicle charging sessions, kWh energy tracking, charging rates, and electricity costs.
* **Multi-Unit Efficiency Calculations:** Automatically computes efficiency in **MPG (US/UK)**, **L/100km**, **km/L**, or **kWh/100mi**.
* **Expense Patterns:** Monitor fuel and charging expense trends over time.

### Cost of Ownership Analytics
* **Total Expense Breakdown:** In-depth visual breakdown comparing maintenance, fuel, charging, and part expenses.
* **Cost Metrics:** Calculate precise cost-per-mile / cost-per-kilometer metrics and operational cost trends over time.

### NHTSA Safety Recalls & Campaign Management
* **Recall Lookup & Status Tracking:** Query the official **NHTSA Recall API** for safety recalls matching your vehicle's **year, make, and model**, and track campaign resolution status (Open, Serviced/Completed, Does Not Affect) per vehicle.
* **VIN Verification on NHTSA.gov:** NHTSA's public API does not support VIN-specific recall lookups, so results cover the general year/make/model. If a VIN is saved, Vectura Garage provides a one-tap link to NHTSA.gov's VIN lookup to confirm which recalls actually apply to your vehicle.

### OBD2 Vehicle Diagnostics
* **Bluetooth OBD2 Scanner:** Connect to standard Bluetooth OBD2 adapters to read live engine telemetry (RPM, speed, coolant temperature, fuel level, VIN) and scan diagnostic trouble codes (DTCs).

### Vehicle Parts Directory & Estimator
* **Parts Cheat Sheet:** Track exact part numbers and specifications for essential components—such as oil filters, air filters, cabin filters, spark plugs, wiper blades, tire sizes, battery types, and fluid capacities.
* **Cost Estimator:** Estimate parts costs and plan upcoming routine replacement budgets accurately.

### PDF Report Export
* **Exportable Maintenance Histories:** Generate professional, formatted PDF service records ready for personal archiving, insurance, or vehicle resale value verification.

### Home Screen Widgets & Launcher Shortcuts
* **Android Glance Widgets:** Access home screen widgets for viewing maintenance status, logging fuel fill-ups, or updating vehicle odometers.
* **Quick Launcher Shortcuts:** Fast action shortcuts on the app icon for quick access to fuel logging and odometer updates.

### Privacy & Data Backup
* **Local-First Storage:** Fully functional offline data storage backed by **Room Persistence Library**.
* **Self-Hosted LubeLogger Sync:** Seamlessly sync service records and fuel fill-up logs with your personal LubeLogger server.
* **Full ZIP Backup & Restore:** Export your entire garage as a single `.zip` containing the Room SQLite database and your vehicle photo library, and restore it on any device. Restores are validated (schema version check, Zip Slip protection) before any live data is replaced.
* **Automatic Local Folder Backup:** Write `garage-backup.zip` to a folder of your choice via the Storage Access Framework.
* **Secure WebDAV Cloud Backup:** Schedule or run automated uploads of the same ZIP backup to a WebDAV server, backed by **AndroidX Security Crypto** for credential protection.

---

## How Vectura Garage Works

A few behaviors that aren't obvious from the UI alone:

* **Current mileage is computed, not stored.** A vehicle's current odometer is the **highest mileage recorded across all of its maintenance records, fuel fill-ups, and EV charging sessions**. Maintenance suggestions, reminders, widgets, and the dashboard all use this value.
* **Odometer updates are log entries.** "Update Odometer" (dialog, widget, or launcher shortcut) saves a zero-cost *Odometer Check-in* maintenance record, which then feeds the computed current mileage.
* **Recalls are year/make/model-level.** See [NHTSA Safety Recalls](#nhtsa-safety-recalls--campaign-management); use the NHTSA.gov VIN link for vehicle-specific confirmation.
* **Backups are complete snapshots.** A backup is the raw database plus images, so restoring replaces *all* current data. Backups from a newer app version are rejected rather than risking an unreadable database.

---

## Technical Stack & Architecture

Vectura Garage is engineered according to modern Android development standards following Clean Architecture and MVVM patterns:

| Layer / Library | Technology | Description |
| :--- | :--- | :--- |
| **Language** | [Kotlin 2.4](https://kotlinlang.org/) | Modern concise language for Android development |
| **UI Framework** | [Jetpack Compose](https://developer.android.com/jetpack/compose) + [Material 3](https://m3.material.io/) | Declarative UI toolkit with dynamic color support |
| **Architecture** | MVVM + Clean Architecture | Unidirectional data flow and clear separation of concerns |
| **Dependency Injection** | [Hilt](https://developer.android.com/training/dependency-injection/hilt-android) | Standardized compile-time dependency injection framework |
| **Database** | [Room](https://developer.android.com/training/data-storage/room) | Local SQLite persistence library with schema migrations |
| **Preferences & Crypto** | [DataStore](https://developer.android.com/topic/libraries/architecture/datastore) + [Security Crypto](https://developer.android.com/topic/security/data) | Reactive settings storage and encrypted credentials |
| **Asynchronous Programming** | [Kotlin Coroutines & Flow](https://kotlinlang.org/docs/coroutines-overview.html) | Asynchronous stream processing and state management |
| **Background Tasks** | [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager) | Reliable periodic background task scheduling |
| **Camera & Barcode Scanning** | [CameraX](https://developer.android.com/training/camerax) + [ZXing Embedded](https://github.com/journeyapps/zxing-android-embedded) | Open-source, on-device camera barcode scanning for VINs |
| **App Widgets** | [Android Glance](https://developer.android.com/jetpack/compose/glance) | Declarative Compose-based home screen app widgets |
| **Networking** | [Retrofit](https://square.github.io/retrofit/) + [OkHttp](https://square.github.io/okhttp/) + [Gson](https://github.com/google/gson) | Type-safe HTTP client for NHTSA API & WebDAV communication |
| **Image Loading** | [Coil 3](https://coil-kt.github.io/coil/) | Kotlin-first image loading library for Compose |

---

## Project Structure

```text
Garage/
├── app/
│   ├── src/main/
│   │   ├── java/com/fearmikey/garage/
│   │   │   ├── data/             # Local Room DB, Entities, DAOs, Repositories, DTOs & Fuel Engine
│   │   │   │   ├── fuel/         # Fuel economy calculator & logs
│   │   │   │   ├── local/        # Room database, converters & preferences
│   │   │   │   ├── remote/       # Retrofit APIs (NHTSA VIN Decoder & Recalls)
│   │   │   │   ├── repository/   # Data repositories & WebDAV cloud sync
│   │   │   │   └── schedule/     # Maintenance schedule rules engine
│   │   │   ├── di/               # Hilt Dependency Injection modules
│   │   │   ├── notification/     # WorkManager background workers & notifications
│   │   │   ├── ui/               # Jetpack Compose UI screens, ViewModels & Material 3 theme
│   │   │   │   ├── components/   # Reusable UI components
│   │   │   │   ├── cost/         # Cost of ownership screen & analytics
│   │   │   │   ├── dashboard/    # Fleet overview dashboard
│   │   │   │   ├── fuel/         # Fuel economy & logging UI
│   │   │   │   ├── maintenance/  # Timeline, suggestions & PDF export
│   │   │   │   ├── recall/       # NHTSA safety recall screen
│   │   │   │   ├── reminder/     # Maintenance reminders UI
│   │   │   │   ├── settings/     # App settings & cloud backup options
│   │   │   │   ├── vehicle/      # Vehicle detail, specs, parts & VIN scanner
│   │   │   │   └── theme/        # Material Design 3 colors, typography & theme
│   │   │   ├── util/             # Helpers (VIN validator, formatters, unit converters)
│   │   │   └── widget/           # Android Glance home screen widget & receiver
│   │   └── res/                  # Android resources (Strings, Drawables, XML)
│   └── src/test/                 # Unit tests for repositories, viewmodels & rules engine
├── gradle/                       # Gradle wrapper & Version Catalog (libs.versions.toml)
├── CHANGELOG.md                  # Version release history
├── LICENSE                       # MIT License
├── README.md                     # Project documentation
```

---

## Getting Started

### Prerequisites

* **Android Studio:** Ladybug (2024.2.1) or newer recommended
* **JDK:** Java 17 or higher
* **Android SDK:** Min SDK 29 (Android 10) / Target SDK 37

### Installation

1. **Clone the repository**
   ```bash
   git clone https://github.com/fearmikey/Garage.git
   cd Garage
   ```
2. **Open in Android Studio**
   Open the `Garage` project directory in Android Studio.
3. **Sync Gradle**
   Allow Gradle to download dependencies and sync project files.
4. **Run the Application**
   Select a connected device or emulator running Android 10+ (API 29+) and click **Run** (`Shift + F10`).

---

## Building & Testing

### Assemble Debug Build
```bash
./gradlew assembleDebug
```

### Run Unit Tests
```bash
./gradlew test
```

---

## Changelog

See the [CHANGELOG.md](CHANGELOG.md) file for details on version updates and release history.

---

## Credits & Attribution

* Automotive brand vector emblems provided by [Simple Icons](https://simpleicons.org) (CC0 1.0 Universal). All brand logos and trademarks are the property of their respective owners.

---

## License

This project is licensed under the **MIT License**. See the [LICENSE](LICENSE) file for full details.
