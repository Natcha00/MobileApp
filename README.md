# MobileApp (Kotlin + Jetpack Compose)

This project is a Kotlin Android app scaffold that recreates your Walk-In Booking wizard flow:

- `Pet` -> `Service` -> `Boarding/Swimming` -> `Confirm` -> `Success`
- Main implementation: `app/src/main/java/com/example/mobileapp/ui/WalkInWizardScreen.kt`
- Data/state models: `app/src/main/java/com/example/mobileapp/ui/WalkInModels.kt`

## Open in Android Studio

1. Open this folder in Android Studio.
2. Let Gradle sync and download Android dependencies.
3. Run on emulator/device.

## Notes

- The UI and logic are intentionally aligned to your React wizard behavior and step transitions.
- If you want, the next iteration can split each step into separate files matching your original component names (`StepService`, `StepBoarding`, etc.) for easier long-term maintenance.
