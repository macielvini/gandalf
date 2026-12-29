package dev.vini.gandalf

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telephony.PhoneNumberUtils
import android.text.format.DateUtils
import android.util.Log
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SimpleAdapter
import android.widget.TextView
import java.io.File
import java.io.IOException

// ponytail: arquivo texto lido inteiro; trocar por SQLite se um dia precisar de busca
fun history(c: Context) = File(c.filesDir, "blocked.tsv")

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
        // Grava só depois de responder: falha aqui não pode impedir o bloqueio.
        if (block) try {
            history(this).appendText("${System.currentTimeMillis()}\t${call.handle?.schemeSpecificPart.orEmpty()}\n")
        } catch (e: IOException) {
            Log.e("Gandalf", "falha ao gravar histórico", e)
        }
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
        val file = history(this)
        val calls = (if (file.exists()) file.readLines() else emptyList()).asReversed().mapNotNull {
            val (time, number) = it.split('\t').takeIf { p -> p.size == 2 } ?: return@mapNotNull null
            (time.toLongOrNull() ?: return@mapNotNull null) to number
        }
        val rows = calls.map { (time, number) ->
            mapOf(
                "number" to (PhoneNumberUtils.formatNumber(number, "BR") ?: number),
                "date" to DateUtils.formatDateTime(this, time,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME))
        }
        val status = TextView(this).apply {
            textSize = 20f
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            text = if (on) "Bloqueio ativo · ${calls.size} bloqueadas" else "Bloqueio inativo"
        }
        val list = ListView(this).apply {
            adapter = SimpleAdapter(this@MainActivity, rows, android.R.layout.simple_list_item_2,
                arrayOf("number", "date"), intArrayOf(android.R.id.text1, android.R.id.text2))
            setOnItemClickListener { _, _, i, _ ->
                startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", calls[i].second, null)))
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(status)
            addView(list)
        })
    }
}
