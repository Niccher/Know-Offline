# Know Offline

[![Build Status](https://img.shields.io/badge/build-passing-brightgreen.svg)]()
[![Platform](https://img.shields.io/badge/platform-Android-3DDC84.svg)]()
[![License](https://img.shields.io/badge/license-MIT-blue.svg)]()

> A modern productivity app for tracking daily habits.

## About the App & How It Works
Know Offline is designed to help users build and maintain positive routines through consistent habit tracking. The application leverages a robust **MVVM (Model-View-ViewModel) architecture** combined with **Clean Architecture** principles. This ensures a clear separation of concerns, scalability, and testability. 

Data flows unidirectionally from the UI layer to the ViewModels, which interact with domain use cases and repositories to fetch or persist data locally or remotely. State is observed reactively using Kotlin Flows, ensuring the UI remains perfectly in sync with the underlying data state.

## Key Features
- **Real-time syncing**: Automatically synchronizes your habits across multiple devices instantly.
- **Offline support**: Create, update, and manage habits seamlessly without an active internet connection.
- **Dark mode**: A beautifully crafted dark theme for comfortable nighttime usage and battery saving.
- **Habit analytics charts**: Detailed visual insights and statistics to track your progress over time.

## Tech Stack & Dependencies
Know Offline is built entirely with modern Android development tools and libraries:

- **UI/UX:**
  - **Jetpack Compose**: Declarative UI toolkit for building native Android interfaces efficiently and beautifully.
  - **Coil**: Fast, lightweight image loading backed by Kotlin Coroutines.
- **Asynchronous Programming:**
  - **Kotlin Coroutines & Flow**: For robust, non-blocking asynchronous data streams and background processing.
- **Networking:**
  - **Retrofit**: Type-safe HTTP client for effortless and clean network requests.
- **Dependency Injection:**
  - **Hilt**: Simplifies dependency injection across the application, reducing boilerplate.
- **Local Storage:**
  - **Room Database**: Provides an abstraction layer over SQLite for robust and safe local data persistence.

*Target SDK: 34 | Min SDK: 24*

## Getting Started & Prerequisites

### Prerequisites
- **Android Studio Ladybug** (or newer)
- **JDK 17** (or newer)
- **Gradle 8.0+**

### Installation
1. **Clone the repository:**
   ```bash
   git clone https://github.com/yourusername/Know_Offline.git
   ```
2. **Open the project:**
   Launch Android Studio and select `Open an existing project`, then navigate to the cloned `Know_Offline` directory.
3. **Build the project:**
   Allow Gradle to sync all dependencies automatically.
4. **Run the application:**
   Select an emulator or a physical device and click the **Run** button (Shift + F10) or execute the following Gradle command:
   ```bash
   ./gradlew installDebug
   ```

## Configuration & Environment Variables
To keep sensitive information like API keys secure, this project uses local property files. 

1. Locate or create a `local.properties` file in the root directory.
2. Add your sensitive keys here. For example:
   ```properties
   API_KEY="your_super_secret_api_key_here"
   ```
These values are injected during the build process and should **never** be committed to version control.

## Testing
Know Offline includes comprehensive test coverage to ensure stability.

- **Unit Tests (Local):** Run tests for ViewModels, UseCases, and Repositories.
  ```bash
  ./gradlew testDebugUnitTest
  ```
- **Instrumentation Tests (UI):** Run Jetpack Compose and UI tests on an emulator/device.
  ```bash
  ./gradlew connectedDebugAndroidTest
  ```

## Architecture Diagram
![Architecture Diagram Placeholder](https://via.placeholder.com/800x400?text=Insert+Architecture+Diagram+Here)
