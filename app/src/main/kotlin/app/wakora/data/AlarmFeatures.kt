package app.wakora.data

/** What can be set up in an alarm beyond its time and days; its card shows a symbol for each. */
enum class AlarmFeature { GENTLE_WAKE, CHALLENGE, CAST, WEBHOOKS, OWN_SOUND }

/**
 * What is set up in this alarm, in the order the symbols are shown. Only what sets it apart from a
 * plain alarm: webhooks that are switched off or have no address yet, and a sound that is the default anyway do not count.
 */
fun Alarm.features(settings: AppSettings): List<AlarmFeature> = AlarmFeature.entries.filter {
  when (it) {
    AlarmFeature.GENTLE_WAKE -> gentleWake
    AlarmFeature.CHALLENGE -> challenge != Challenge.NONE
    AlarmFeature.CAST -> castDeviceId != null
    AlarmFeature.WEBHOOKS -> activeWebhooks(settings.automationPresets).any { WebhookServices.hasHost(it.targetUrl(settings.webhookServices)) }
    AlarmFeature.OWN_SOUND -> ringtoneUri != null && ringtoneUri != settings.defaultSound
  }
}
