# Primary platform references
Reviewed for handoff on 2026-12-15. Recheck current versions during implementation.

- Android audio input and privileged call capture: https://developer.android.com/media/platform/sharing-audio-input
- Android permissions: https://developer.android.com/reference/android/Manifest.permission
- Android Storage Access Framework: https://developer.android.com/training/data-storage/shared/documents-files/
- Google Play sensitive permissions and accessibility limitations: https://support.google.com/googleplay/android-developer/answer/16558241
- Samsung official call recording and sharing, US participant announcements: https://www.samsung.com/us/support/answer/ANS10004613/
- Apple native recording and transcription: https://support.apple.com/guide/iphone/record-and-transcribe-a-call-iph57c6590e9/ios
- Apple DTS on lack of third party audio access for calls the app does not carry: https://developer.apple.com/forums/thread/841340
- CallKit: https://developer.apple.com/documentation/callkit
- Apple App Review Guidelines, section 2.5.14: https://developer.apple.com/app-store/review/guidelines/
- Drive least privilege scopes: https://developers.google.com/workspace/drive/api/guides/api-specific-auth
- Drive resumable uploads: https://developers.google.com/workspace/drive/api/guides/manage-uploads
- Drive app data folder: https://developers.google.com/workspace/drive/api/guides/appdata
- Google Workspace user data policy: https://developers.google.com/workspace/workspace-api-user-data-developer-policy
- Washington recording law: https://app.leg.wa.gov/RCW/default.aspx?cite=9.73.030
- Oregon statutes, including ORS 165.540: https://www.oregonlegislature.gov/bills_laws/ors/ors165.html

No physical phone or application build was tested in this planning handoff. The exact S26 and Fold8 firmware/carrier/region combination and iOS share/export behavior must be verified by the implementation agent. Legal consent behavior requires review for relevant jurisdictions; links are starting points, not a complete legal opinion.

## V2 sources
- Android notification listener: https://developer.android.com/reference/android/service/notification/NotificationListenerService
- Android audio usage capture restrictions: https://developer.android.com/reference/android/media/AudioAttributes
- iOS call observation: https://developer.apple.com/documentation/callkit/cxcallobserver
- Teams artifacts: https://learn.microsoft.com/en-us/microsoftteams/platform/graph-api/meeting-transcripts/overview-transcripts
- Teams artifact events: https://learn.microsoft.com/graph/teams-changenotifications-callrecording-and-calltranscript
- Zoom Meetings events: https://developers.zoom.us/docs/api/meetings/events/
- Zoom webhook guidance: https://developers.zoom.us/docs/api/webhooks/
- Discord voice compatibility: https://support.discord.com/hc/en-us/articles/38025123604631-Minimum-Client-Version-Requirements-for-Voice-Chat
- WhatsApp Business Platform: https://developers.facebook.com/documentation/business-messaging/whatsapp/overview
