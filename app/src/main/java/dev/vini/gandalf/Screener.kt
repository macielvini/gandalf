package dev.vini.gandalf

import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import java.io.IOException

fun shouldBlock(incoming: Boolean, now: Long, pausedUntil: Long, number: String, allowed: Set<String>) =
    incoming && now >= pausedUntil && number !in allowed

class Screener : CallScreeningService() {
    override fun onScreenCall(call: Call.Details) {
        val number = call.handle?.schemeSpecificPart.orEmpty()
        val block = shouldBlock(call.callDirection == Call.Details.DIRECTION_INCOMING,
            System.currentTimeMillis(), pausedUntil(this), toE164(number), allowed(this))
        respondToCall(call, CallResponse.Builder()
            .setDisallowCall(block)
            .setRejectCall(block)
            .setSkipNotification(block)
            .build())
        Log.i("Gandalf", "block=$block")
        if (!block) return
        try {
            history(this).appendText("${System.currentTimeMillis()}\t$number\n")
        } catch (e: IOException) {
            Log.e("Gandalf", "falha ao gravar histórico", e)
        }
        if (number.isNotEmpty() && notificationsOn(this)) notifyBlocked(this, number)
        refresh?.invoke()
    }
}
