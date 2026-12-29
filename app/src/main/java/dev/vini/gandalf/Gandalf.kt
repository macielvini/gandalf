package dev.vini.gandalf

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telephony.PhoneNumberUtils
import android.text.format.DateUtils
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListAdapter
import android.widget.ListView
import android.widget.SimpleAdapter
import android.widget.TabHost
import android.widget.TabWidget
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

// ponytail: arquivo texto lido inteiro; trocar por SQLite se um dia precisar de busca
fun history(c: Context) = File(c.filesDir, "blocked.tsv")

fun prefs(c: Context) = c.getSharedPreferences("gandalf", Context.MODE_PRIVATE)

// 0 = ativo; Long.MAX_VALUE = pausado até reativar
fun pausedUntil(c: Context) = prefs(c).getLong("pausedUntil", 0)

// A operadora pode entregar o mesmo número com ou sem +55; E.164 iguala os formatos.
fun normalize(number: String) = PhoneNumberUtils.formatNumberToE164(number, "BR") ?: number

fun display(number: String) =
    if (number.isEmpty()) "Número oculto" else PhoneNumberUtils.formatNumber(number, "BR") ?: number

fun allowed(c: Context): Set<String> = prefs(c).getStringSet("allowed", null).orEmpty()

fun setAllowed(c: Context, number: String, allow: Boolean) {
    val n = normalize(number)
    prefs(c).edit().putStringSet("allowed", if (allow) allowed(c) + n else allowed(c) - n).apply()
}

fun dialIntent(number: String) = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))

// Aparelho sem app para o intent mostra um aviso em vez de fechar o Gandalf.
fun Activity.open(intent: Intent) = try {
    startActivity(intent)
} catch (e: ActivityNotFoundException) {
    Toast.makeText(this, "Nenhum app para abrir isso", Toast.LENGTH_SHORT).show()
}

// Redesenha a tela, se estiver aberta. Serviço, receiver e tela rodam na mesma thread principal.
var refresh: (() -> Unit)? = null

// O Android não deixa o app aumentar a importância de um canal já criado: para mudar, troque o id.
const val CHANNEL = "blocked_alert"
const val RELEASE_PAGE = "https://github.com/macielvini/gandalf/releases/latest"

// Compara parte a parte como número; versão em formato inválido nunca é "mais nova".
fun isNewer(latest: String, current: String): Boolean {
    fun parts(v: String) = v.split('.').map { it.toIntOrNull() ?: -1 }
    val new = parts(latest)
    val old = parts(current)
    if (-1 in new || -1 in old) return false
    for (i in 0 until maxOf(new.size, old.size)) {
        val diff = new.getOrElse(i) { 0 }.compareTo(old.getOrElse(i) { 0 })
        if (diff != 0) return diff > 0
    }
    return false
}

const val HISTORY_SHOWN = 500

// Recebe o número já normalizado.
fun shouldBlock(incoming: Boolean, now: Long, pausedUntil: Long, number: String, allowed: Set<String>) =
    incoming && now >= pausedUntil && number !in allowed

// Linhas "horário<TAB>número", da mais nova para a mais antiga; linhas quebradas são ignoradas.
fun parseHistory(lines: List<String>): List<Pair<Long, String>> = lines.asReversed().mapNotNull {
    val (time, number) = it.split('\t').takeIf { p -> p.size == 2 } ?: return@mapNotNull null
    (time.toLongOrNull() ?: return@mapNotNull null) to number
}

// HIGH toca som e salta na tela.
fun createChannel(c: Context) = c.getSystemService(NotificationManager::class.java)
    .createNotificationChannel(
        NotificationChannel(CHANNEL, "Chamadas bloqueadas", NotificationManager.IMPORTANCE_HIGH))

// O Android concede POST_NOTIFICATIONS junto com o papel de filtro de chamadas, sem perguntar.
// Por isso o consentimento fica no app: desligado até o usuário aceitar o popup.
fun notificationsOn(c: Context) = prefs(c).getBoolean("notify", false) &&
    c.getSystemService(NotificationManager::class.java).areNotificationsEnabled() && !channelOff(c)

// O usuário pode desligar só o canal nas configurações do sistema.
fun channelOff(c: Context) = c.getSystemService(NotificationManager::class.java)
    .getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE

fun notifyBlocked(c: Context, number: String) {
    createChannel(c)
    val flags = PendingIntent.FLAG_IMMUTABLE
    val allow = Intent(c, AllowReceiver::class.java).setData(Uri.fromParts("tel", number, null))
    c.getSystemService(NotificationManager::class.java).notify(number, 0,
        Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_missed_call)
            .setContentTitle("Chamada bloqueada")
            .setContentText(display(number))
            .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), flags))
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC) // mostra o número na tela de bloqueio
            .addAction(Notification.Action.Builder(null, "Ligar de volta",
                PendingIntent.getActivity(c, 0,
                    Intent(c, DialActivity::class.java).setData(Uri.fromParts("tel", number, null)),
                    flags)).build())
            .addAction(Notification.Action.Builder(null, "Permitir número",
                PendingIntent.getBroadcast(c, 0, allow, flags))
                // Na tela de bloqueio, só o dono pode mexer na whitelist.
                .apply { if (Build.VERSION.SDK_INT >= 31) setAuthenticationRequired(true) }.build())
            .build())
}

// Sem tela: remove a notificação e abre o discador. Receiver não pode abrir activity no Android 12+.
class DialActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.data?.schemeSpecificPart?.let { number ->
            getSystemService(NotificationManager::class.java).cancel(number, 0)
            open(dialIntent(number))
        }
        finish()
    }
}

class AllowReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val number = intent.data?.schemeSpecificPart ?: return
        setAllowed(c, number, true)
        c.getSystemService(NotificationManager::class.java).cancel(number, 0)
        refresh?.invoke()
    }
}

class Screener : CallScreeningService() {
    override fun onScreenCall(call: Call.Details) {
        // Sem READ_CONTACTS, o Android só repassa chamadas de quem não está nos contatos.
        val number = call.handle?.schemeSpecificPart.orEmpty()
        val block = shouldBlock(call.callDirection == Call.Details.DIRECTION_INCOMING,
            System.currentTimeMillis(), pausedUntil(this), normalize(number), allowed(this))
        respondToCall(call, CallResponse.Builder()
            .setDisallowCall(block)
            .setRejectCall(block)
            .setSkipNotification(block)
            .build())
        Log.i("Gandalf", "block=$block") // não registrar o número
        // Grava só depois de responder: falha aqui não pode impedir o bloqueio.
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

class MainActivity : Activity() {
    // As views são montadas uma vez; render() só troca os dados, para a lista não voltar ao topo.
    private lateinit var status: TextView
    private lateinit var activate: Button
    private val rows = mutableListOf<Map<String, String>>()
    private val blockedNumbers = mutableListOf<String>()
    private val allowedNumbers = mutableListOf<String>()
    private lateinit var blockedItems: SimpleAdapter
    private lateinit var allowedItems: ArrayAdapter<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createChannel(this) // precisa existir para a tela de notificações do sistema permitir ativar
        buildScreen()
        if (savedInstanceState != null) return // girar a tela não repete a checagem nem o pedido
        checkUpdate()
        if (!isActive()) requestRole(ROLE_ON_OPEN)
    }

    private fun isActive() =
        getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)

    private fun requestRole(code: Int) = startActivityForResult(getSystemService(RoleManager::class.java)
        .createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), code)

    // Depois de recusas seguidas o Android ignora o pedido; aí só resta a tela do sistema.
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != ROLE_ON_BUTTON || resultCode == RESULT_OK) return
        AlertDialog.Builder(this).setTitle("Bloqueio não ativado")
            .setMessage("Nos apps padrão do sistema, escolha o Gandalf como app de identificação de chamadas e spam.")
            .setNegativeButton("Agora não", null)
            .setPositiveButton("Abrir configurações") { _, _ ->
                open(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        refresh = ::render
        render()
    }

    override fun onPause() {
        refresh = null
        super.onPause()
    }

    // O GitHub redireciona a página para .../tag/vX.Y.Z, então não precisa de API nem de JSON.
    // Sem rede, não faz nada.
    private fun checkUpdate() = thread {
        val latest = runCatching {
            val connection = URL(RELEASE_PAGE).openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.getHeaderField("Location")?.substringAfterLast("/v", "")
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
        val current = packageManager.getPackageInfo(packageName, 0).versionName
        if (latest == null || current == null || !isNewer(latest, current)) return@thread
        runOnUiThread {
            if (!isDestroyed) AlertDialog.Builder(this).setTitle("Versão $latest disponível")
                .setNegativeButton("Agora não", null)
                .setPositiveButton("Baixar") { _, _ ->
                    open(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASE_PAGE)))
                }
                .show()
        }
    }

    private fun setPausedUntil(time: Long) {
        prefs(this).edit().putLong("pausedUntil", time).apply()
        render()
    }

    private fun choosePause() {
        val hours = longArrayOf(1, 8, 24)
        AlertDialog.Builder(this).setTitle("Pausar bloqueio")
            .setItems(arrayOf("Por 1 hora", "Por 8 horas", "Por 24 horas", "Até eu reativar")) { _, i ->
                setPausedUntil(hours.getOrNull(i)?.let {
                    System.currentTimeMillis() + it * DateUtils.HOUR_IN_MILLIS } ?: Long.MAX_VALUE)
            }.show()
    }

    private fun chooseAction(number: String) {
        if (number.isEmpty()) return
        val isAllowed = normalize(number) in allowed(this)
        AlertDialog.Builder(this).setTitle(display(number))
            .setItems(arrayOf("Ligar", "Salvar contato",
                if (isAllowed) "Voltar a bloquear" else "Permitir número")) { _, i ->
                when (i) {
                    0 -> open(dialIntent(number))
                    1 -> open(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, number))
                    2 -> { setAllowed(this, number, !isAllowed); render() }
                }
            }.show()
    }

    private fun confirmClear() {
        AlertDialog.Builder(this).setTitle("Limpar histórico?")
            .setMessage("Todos os registros de chamadas bloqueadas serão apagados.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Limpar") { _, _ -> history(this).delete(); render() }
            .show()
    }

    private fun explainNotifications() {
        AlertDialog.Builder(this).setTitle("Notificar quando uma chamada é bloqueada?")
            .setMessage("Ao receber uma chamada, o app vai enviar uma notificação, você pode retornar a chamada ou permitir o número.")
            .setNegativeButton("Agora não", null)
            .setPositiveButton("Ativar") { _, _ -> enableNotifications() }
            .show()
    }

    private fun setNotify(on: Boolean) {
        prefs(this).edit().putBoolean("notify", on).apply()
        render()
    }

    private fun enableNotifications() {
        setNotify(true)
        if (notificationsOn(this)) return
        // Com o canal desligado, o pedido de permissão não mostraria nada.
        if (getSystemService(NotificationManager::class.java).areNotificationsEnabled() && channelOff(this)) {
            open(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL))
            return
        }
        val permission = Manifest.permission.POST_NOTIFICATIONS
        // Depois de duas recusas o Android ignora o pedido; aí só resta a tela do sistema.
        if (Build.VERSION.SDK_INT >= 33 &&
            (shouldShowRequestPermissionRationale(permission) || !prefs(this).getBoolean("asked", false))) {
            prefs(this).edit().putBoolean("asked", true).apply()
            requestPermissions(arrayOf(permission), 2)
        } else open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.clear()
        // O título vira a descrição do ícone (leitor de tela e toque longo).
        fun button(title: String, icon: Int, onClick: () -> Unit) {
            menu.add(title).setIcon(icon).setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_ALWAYS)
                .setOnMenuItemClickListener { onClick(); true }
        }
        if (isActive()) {
            if (System.currentTimeMillis() < pausedUntil(this))
                button("Reativar bloqueio", R.drawable.ic_play) { setPausedUntil(0) }
            else button("Pausar bloqueio", R.drawable.ic_pause) { choosePause() }
        }
        if (notificationsOn(this)) button("Desativar notificações", R.drawable.ic_bell) { setNotify(false) }
        else button("Ativar notificações", R.drawable.ic_bell_off) { explainNotifications() }
        if (history(this).length() > 0)
            menu.add("Limpar histórico").setOnMenuItemClickListener { confirmClear(); true }
        return true
    }

    private fun numberList(items: ListAdapter, numbers: List<String>, empty: String) = FrameLayout(this).apply {
        val message = TextView(context).apply {
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            text = empty
        }
        addView(message)
        addView(ListView(context).apply {
            adapter = items
            emptyView = message
            setOnItemClickListener { _, _, i, _ -> chooseAction(numbers[i]) }
        })
    }

    private fun buildScreen() {
        status = TextView(this).apply {
            textSize = 20f
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        activate = Button(this).apply {
            text = "Ativar bloqueio"
            setOnClickListener { requestRole(ROLE_ON_BUTTON) }
        }
        blockedItems = SimpleAdapter(this, rows, android.R.layout.simple_list_item_2,
            arrayOf("number", "date"), intArrayOf(android.R.id.text1, android.R.id.text2))
        allowedItems = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf<String>())
        val blockedList = numberList(blockedItems, blockedNumbers, "Nenhuma chamada bloqueada.")
        val whitelist = numberList(allowedItems, allowedNumbers,
            "Nenhum número permitido. Toque em um número bloqueado para permitir.")
        val tabs = TabHost(this, null).apply { // só este construtor carrega o layout padrão das abas
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TabWidget(context).apply { id = android.R.id.tabs })
                addView(FrameLayout(context).apply { id = android.R.id.tabcontent })
            })
            setup()
            addTab(newTabSpec("blocked").setIndicator("Bloqueados").setContent { blockedList })
            addTab(newTabSpec("allowed").setIndicator("Whitelist").setContent { whitelist })
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(status)
            addView(activate)
            addView(tabs)
        })
    }

    private fun render() {
        invalidateOptionsMenu()
        val on = isActive()
        val file = history(this)
        val calls = parseHistory(if (file.exists()) file.readLines() else emptyList())
        val until = pausedUntil(this)
        val paused = System.currentTimeMillis() < until
        val allowed = allowed(this)
        val shown = calls.take(HISTORY_SHOWN)
        status.text = when {
            !on -> "Bloqueio inativo"
            !paused -> "Bloqueio ativo · ${calls.size} bloqueadas"
            until == Long.MAX_VALUE -> "Bloqueio pausado"
            else -> "Bloqueio pausado até " + DateUtils.formatDateTime(this, until,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
        }
        activate.visibility = if (on) View.GONE else View.VISIBLE
        blockedNumbers.clear()
        blockedNumbers.addAll(shown.map { it.second })
        rows.clear()
        rows.addAll(shown.map { (time, number) ->
            mapOf(
                "number" to display(number),
                "date" to DateUtils.formatDateTime(this, time,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME) +
                    if (normalize(number) in allowed) " · permitido" else "")
        })
        blockedItems.notifyDataSetChanged()
        allowedNumbers.clear()
        allowedNumbers.addAll(allowed.sorted())
        allowedItems.clear()
        allowedItems.addAll(allowedNumbers.map(::display))
    }

    private companion object {
        const val ROLE_ON_OPEN = 1
        const val ROLE_ON_BUTTON = 3
    }
}
