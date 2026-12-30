package app.spendguard.capture

import android.app.Notification
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.spendguard.SpendGuardApp
import app.spendguard.data.Store

/** Looks only at notifications from your SMS app and UPI apps; everything else is dropped unread. */
class CaptureService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (Store.ALERTS !in (application as SpendGuardApp).store.agreed) return
        if (sbn.packageName !in Store.PAYMENT_APPS && sbn.packageName != Telephony.Sms.getDefaultSmsPackage(this)) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
        val alert = Alerts.parse(title, body) ?: return
        val at = if (n.`when` > 0) n.`when` else sbn.postTime
        (application as SpendGuardApp).store.capture(alert, "$at:${body.hashCode()}", at)
    }
}
