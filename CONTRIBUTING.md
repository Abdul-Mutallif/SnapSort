# Contributing to SnapSort

Contributions are welcome! To keep SnapSort fast, tiny, and trustworthy:

1. **No network, analytics, or third-party ad/tracker SDKs** will ever be accepted.
2. Keep APK size and dependency count minimal (standard AndroidX libraries only).
3. Run unit tests and release lint checks before opening a PR:

```bash
./gradlew testDebugUnitTest lintVitalRelease assembleRelease
```
