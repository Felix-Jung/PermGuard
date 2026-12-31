package com.permguard.app.noir

object Exposure {

    private val MAP: Map<String, Set<DataType>> = mapOf(
        "ACCESS_FINE_LOCATION" to setOf(DataType.LOCATION),
        "ACCESS_COARSE_LOCATION" to setOf(DataType.LOCATION),
        "ACCESS_BACKGROUND_LOCATION" to setOf(DataType.LOCATION),
        "BLUETOOTH_SCAN" to setOf(DataType.LOCATION),
        "ACTIVITY_RECOGNITION" to setOf(DataType.LOCATION),
        "READ_CONTACTS" to setOf(DataType.CONTACTS),
        "READ_SMS" to setOf(DataType.SMS),
        "RECEIVE_SMS" to setOf(DataType.SMS),
        "READ_CALL_LOG" to setOf(DataType.CALLS),
        "READ_PHONE_STATE" to setOf(DataType.IDENTITY),
        "READ_PHONE_NUMBERS" to setOf(DataType.IDENTITY),
        "READ_PRIVILEGED_PHONE_STATE" to setOf(DataType.IDENTITY),
        "RECORD_AUDIO" to setOf(DataType.MIC),
        "CAPTURE_AUDIO_OUTPUT" to setOf(DataType.MIC),
        "CAPTURE_VOICE_COMMUNICATION_OUTPUT" to setOf(DataType.MIC),
        "CAMERA" to setOf(DataType.CAMERA),
        "FOREGROUND_SERVICE_MEDIA_PROJECTION" to setOf(DataType.SCREEN),
        "QUERY_ALL_PACKAGES" to setOf(DataType.APPS),
        "GET_INSTALLED_APPS" to setOf(DataType.APPS),
        "PACKAGE_USAGE_STATS" to setOf(DataType.APPS),
        "MANAGE_EXTERNAL_STORAGE" to setOf(DataType.FILES),
        "READ_MEDIA_IMAGES" to setOf(DataType.FILES),
        "READ_MEDIA_VISUAL_USER_SELECTED" to setOf(DataType.FILES),
        "READ_MEDIA_VIDEO" to setOf(DataType.FILES),
        "READ_MEDIA_AUDIO" to setOf(DataType.FILES),
        "READ_EXTERNAL_STORAGE" to setOf(DataType.FILES),
        "READ_CALENDAR" to setOf(DataType.CALENDAR),
        "GET_ACCOUNTS" to setOf(DataType.ACCOUNTS)
    )

    fun dataTypes(permissions: List<String>): List<DataType> =
        permissions.flatMap { MAP[it].orEmpty() }.distinct().sortedBy { it.ordinal }

    fun hostOf(url: String): String? {
        val authority = url.substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
        if (authority.isBlank()) return null
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']').removePrefix("[")
        } else {
            authority.substringBefore(':')
        }.lowercase()
        return host.takeIf { it.contains('.') && it.isNotBlank() }
    }
}
