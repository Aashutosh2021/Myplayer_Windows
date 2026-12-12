package com.example.myplayer

object BuildConfig {
    const val DEBUG = false
    const val APPLICATION_ID = "com.example.myplayer"
    const val BUILD_TYPE = "release"
    const val VERSION_CODE = 72
    const val VERSION_NAME = "7.2"
    const val PLAY_INTEGRITY_PROJECT_NUMBER = "0"
    const val LASTFM_API_KEY = ""

    private val telemetryProps: java.util.Properties by lazy {
        java.util.Properties().apply {
            runCatching {
                BuildConfig::class.java.classLoader
                    ?.getResourceAsStream("myplayer_telemetry.properties")
                    ?.use { load(it) }
            }
        }
    }

    val TELEMETRY_BASE_URL: String by lazy {
        System.getenv("TELEMETRY_BASE_URL")?.trim()?.takeIf { it.isNotEmpty() }
            ?: telemetryProps.getProperty("TELEMETRY_BASE_URL")?.trim()?.takeIf { it.isNotEmpty() }
            ?: "https://your-myplayer-telemetry.vercel.app"
    }

    val TELEMETRY_API_KEY: String by lazy {
        System.getenv("TELEMETRY_API_KEY")?.trim()?.takeIf { it.isNotEmpty() }
            ?: telemetryProps.getProperty("TELEMETRY_API_KEY")?.trim()
            ?: ""
    }
}
