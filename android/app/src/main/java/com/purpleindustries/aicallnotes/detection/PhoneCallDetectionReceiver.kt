package com.purpleindustries.aicallnotes.detection

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.purpleindustries.aicallnotes.CallNotesApplication
import java.util.concurrent.Executors

/**
 * Opt-in cellular call-state detection only. No phone number, call log, audio, accessibility data,
 * or third-party calling-app event is read, and this receiver has no path to start the microphone.
 */
class PhoneCallDetectionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val preferences = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
        if (!preferences.getBoolean(PHONE_DETECTION_ENABLED, false)) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            preferences.edit().putString(PHONE_DETECTION_ERROR, "Phone-state permission is unavailable; detection is paused").apply()
            return
        }
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        if (state !in setOf(TelephonyManager.EXTRA_STATE_RINGING, TelephonyManager.EXTRA_STATE_OFFHOOK, TelephonyManager.EXTRA_STATE_IDLE)) return
        val pending = goAsync()
        executor.execute {
            try {
                val archive = (context.applicationContext as CallNotesApplication).archive
                val activeId = preferences.getString(ACTIVE_CALL_ID, null)
                when (state) {
                    TelephonyManager.EXTRA_STATE_RINGING -> if (activeId == null) {
                        val event = archive.recordDetectedPhoneCall("incoming")
                        check(preferences.edit().putString(ACTIVE_CALL_ID, event.record.id).commit()) { "Could not persist detection state" }
                    }
                    TelephonyManager.EXTRA_STATE_OFFHOOK -> if (activeId == null) {
                        val event = archive.recordDetectedPhoneCall("unknown")
                        check(preferences.edit().putString(ACTIVE_CALL_ID, event.record.id).commit()) { "Could not persist detection state" }
                    } else {
                        archive.updateDetectedPhoneCall(activeId, "active")
                    }
                    TelephonyManager.EXTRA_STATE_IDLE -> {
                        if (activeId != null) archive.updateDetectedPhoneCall(activeId, "ended")
                        preferences.edit().remove(ACTIVE_CALL_ID).apply()
                    }
                }
                preferences.edit().remove(PHONE_DETECTION_ERROR).apply()
            } catch (_: Exception) {
                preferences.edit().putString(
                    PHONE_DETECTION_ERROR,
                    "A phone event could not be saved. No audio was recorded; existing archive files were preserved.",
                ).apply()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val SETTINGS = "settings"
        const val PHONE_DETECTION_ENABLED = "phoneDetection"
        const val PHONE_DETECTION_ERROR = "phoneDetectionError"
        const val ACTIVE_CALL_ID = "activePhoneCallId"
        private val executor = Executors.newSingleThreadExecutor()
    }
}
