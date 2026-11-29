package `in`.loopax.ramiz.eventflow.core.net

import kotlinx.serialization.json.Json

/** One JSON setup for the whole app. The API may add fields at any time, so unknown keys are ignored. */
val EfJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    encodeDefaults = true
    isLenient = true // money may come as "18500.00" or 18500
}
