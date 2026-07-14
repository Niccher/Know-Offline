# Know Offline

[![Build Status](https://img.shields.io/badge/build-passing-brightgreen.svg)]()
[![Platform](https://img.shields.io/badge/platform-Android-3DDC84.svg)]()
[![License](https://img.shields.io/badge/license-MIT-blue.svg)]()

> An offline, private, ChatGPT/Gemini-like AI assistant running locally on your device.

## About the App & How It Works
Know Offline is a fully functional, ChatGPT/Gemini/DeepSeek-like conversational AI assistant that runs **entirely offline** on your Android device. Once you download your preferred AI model (e.g., Llama, Gemma, Phi, Qwen, or SmolLM), the app performs all AI inference locally. **A data connection is only required during the initial model download.** After that, you can chat with the AI anywhere, anytime, with zero internet connection, guaranteeing absolute privacy and no server-side tracking.

The application leverages a robust **MVVM (Model-View-ViewModel) architecture** combined with **Clean Architecture** principles. Data flows unidirectionally from the UI layer to the ViewModels, and state is observed reactively using Kotlin Flows, ensuring the chat interface remains perfectly in sync with the local AI engine.

## Key Features
- **ChatGPT-like Experience**: A familiar, intuitive chat interface for interacting with advanced Large Language Models.
- **100% Offline AI**: Chat completely offline. No data is sent to the cloud, ensuring maximum privacy.
- **Downloadable Models**: Choose from a variety of models (Ungated/Gated) to balance speed, size, and reasoning capability.
- **Dark mode**: A beautifully crafted dark theme for comfortable nighttime usage and battery saving.

## Tech Stack & Dependencies
Know Offline is built using robust, reliable Android development patterns and libraries:

- **Language:**
  - **Java 11**: The core application logic is written purely in Java, ensuring broad compatibility and straightforward syntax.
- **UI/UX:**
  - **XML Layouts & Material Design**: Traditional, highly optimized Android XML layouts combined with standard Material Components.
  - **RecyclerView**: For highly efficient, scrollable chat history rendering.
- **AI / Machine Learning:**
  - **MediaPipe LLM Inference API**: Powering the local AI engine (`tasks-genai`) to run Large Language Models natively and efficiently on-device.
- **Asynchronous Programming & Services:**
  - **Foreground Services & LocalBroadcastManager**: Used for reliable, uninterrupted background model downloads and cross-component communication.
- **Dependency Injection:**
  - **Manual / Singleton Pattern**: Avoiding heavy frameworks like Hilt or Dagger to keep the app extremely lightweight.
- **Local Storage:**
  - **Room Database**: Provides an abstraction layer over SQLite for robust and safe local data persistence of chat history.

*Target SDK: 34 | Min SDK: 31*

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
