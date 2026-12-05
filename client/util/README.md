# LogDate Utilities Module

This module provides common utility functions and extensions used throughout the LogDate application. It offers cross-platform implementations for common tasks related to dates, times and coroutine dispatchers.

## Features

### Date and Time Utilities

- **Date Formatting**: Platform-specific date formatting with consistent cross-platform APIs
- **Time Calculations**: Functions for calculating time differences, week numbers, and relative dates
- **ISO 8601 Compliance**: Week calculations following the ISO standard
- **Locale Awareness**: Dates and times follow the device locale, and times follow the person's
  12- or 24-hour clock setting (`HourCycle`, `SystemClockFormat`)

## Usage Examples

### Date Formatting

```kotlin
import app.logdate.util.formatClockTime
import app.logdate.util.formatDateLocalized
import app.logdate.util.toReadableDateShort
import kotlinx.datetime.LocalDate
import kotlin.time.Clock

// Get readable time from an Instant
val now = Clock.System.now()
val timeString = now.formatClockTime() // e.g. "3:30 PM", or "15:30" on a 24-hour clock

// Format a date according to the current locale
val date = LocalDate(2025, 6, 5)
val formattedDate = formatDateLocalized(date) // e.g. "June 5, 2025"

// Get a short readable date (omits year if current year)
val shortDate = date.toReadableDateShort() // e.g. "June 5", or "5 juin" in French
```

In Compose, use `clockTime()` and `dateAndClockTime()` from `app.logdate.ui.common.formatting`
instead. They recompose when the clock setting changes and honor `LocalHourCycle`, which
screenshot scenes pin.

### Week Calculations

```kotlin
import app.logdate.util.weekOfYear
import kotlinx.datetime.LocalDateTime

// Get the ISO 8601 week of the year
val dateTime = LocalDateTime(2025, 6, 15, 0, 0)
val weekNum = dateTime.weekOfYear // 24
```

## Platform-Specific Implementations

This module uses Kotlin Multiplatform's expect/actual pattern to provide optimal implementations for:

- Android
- iOS
- JVM (Desktop)
- Wasm/JS

Each platform uses the most appropriate native APIs while maintaining a consistent interface.

## Testing

The module includes thorough tests for all utilities to ensure consistent behavior across platforms:

- Date/time formatting tests
- Week calculation tests

Run tests with:

```bash
./gradlew :client:util:jvmTest
```
