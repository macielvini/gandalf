package dev.vini.gandalf

import android.app.Activity
import android.app.role.RoleManager
import android.os.Bundle
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import android.view.Gravity
import android.widget.TextView

class Screener : CallScreeningService() {
    override fun onScreenCall(call: Call.Details) {
        // Sem READ_CONTACTS, o Android só repassa chamadas de quem não está nos contatos.
        val block = call.callDirection == Call.Details.DIRECTION_INCOMING
        respondToCall(call, CallResponse.Builder()
            .setDisallowCall(block)
            .setRejectCall(block)
            .setSkipNotification(block)
            .build())
        Log.i("Gandalf", "block=$block") // não registrar o número
    }
}

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val rm = getSystemService(RoleManager::class.java)
        if (!rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING))
            startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), 1)
    }

    override fun onResume() {
        super.onResume()
        val on = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        setContentView(TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 24f
            text = if (on) "Bloqueio ativo" else "Bloqueio inativo"
        })
    }
}
