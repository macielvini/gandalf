package dev.vini.gandalf

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import android.text.format.DateUtils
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

fun dialIntent(number: String) = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))

// Aparelho sem app para o intent mostra um aviso em vez de fechar o Gandalf.
fun Activity.open(intent: Intent) = try {
    startActivity(intent)
} catch (e: ActivityNotFoundException) {
    Toast.makeText(this, "Nenhum app para abrir isso", Toast.LENGTH_SHORT).show()
}

const val HISTORY_SHOWN = 500

class MainScreen(private val activity: Activity) {
    // As views são montadas uma vez; render() só troca os dados, para a lista não voltar ao topo.
    private lateinit var status: TextView
    private lateinit var activate: Button
    private val rows = mutableListOf<Map<String, String>>()
    private val blockedNumbers = mutableListOf<String>()
    private val allowedNumbers = mutableListOf<String>()
    private lateinit var blockedItems: SimpleAdapter
    private lateinit var allowedItems: ArrayAdapter<String>

    fun create(firstStart: Boolean) {
        createChannel(activity) // precisa existir para a tela de notificações do sistema permitir ativar
        buildScreen()
        if (!firstStart) return // girar a tela não repete a checagem nem o pedido
        checkUpdate(activity)
        if (!isActive()) requestRole(ROLE_ON_OPEN)
    }

    fun resume() {
        refresh = ::render
        render()
    }

    fun pause() {
        refresh = null
    }

    private fun isActive() =
        activity.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)

    private fun requestRole(code: Int) = activity.startActivityForResult(
        activity.getSystemService(RoleManager::class.java)
            .createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), code)

    // Depois de recusas seguidas o Android ignora o pedido; aí só resta a tela do sistema.
    fun onResult(requestCode: Int, resultCode: Int) {
        if (requestCode != ROLE_ON_BUTTON || resultCode == Activity.RESULT_OK) return
        AlertDialog.Builder(activity).setTitle("Bloqueio não ativado")
            .setMessage("Nos apps padrão do sistema, escolha o Gandalf como app de identificação de chamadas e spam.")
            .setNegativeButton("Agora não", null)
            .setPositiveButton("Abrir configurações") { _, _ ->
                activity.open(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }
            .show()
    }

    private fun setPausedUntil(time: Long) {
        prefs(activity).edit().putLong("pausedUntil", time).apply()
        render()
    }

    private fun choosePause() {
        val hours = longArrayOf(1, 8, 24)
        AlertDialog.Builder(activity).setTitle("Pausar bloqueio")
            .setItems(arrayOf("Por 1 hora", "Por 8 horas", "Por 24 horas", "Até eu reativar")) { _, i ->
                setPausedUntil(hours.getOrNull(i)?.let {
                    System.currentTimeMillis() + it * DateUtils.HOUR_IN_MILLIS } ?: Long.MAX_VALUE)
            }.show()
    }

    private fun chooseAction(number: String) {
        if (number.isEmpty()) return
        val isAllowed = normalize(number) in allowed(activity)
        AlertDialog.Builder(activity).setTitle(display(number))
            .setItems(arrayOf("Ligar", "Salvar contato",
                if (isAllowed) "Voltar a bloquear" else "Permitir número")) { _, i ->
                when (i) {
                    0 -> activity.open(dialIntent(number))
                    1 -> activity.open(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, number))
                    2 -> { setAllowed(activity, number, !isAllowed); render() }
                }
            }.show()
    }

    private fun confirmClear() {
        AlertDialog.Builder(activity).setTitle("Limpar histórico?")
            .setMessage("Todos os registros de chamadas bloqueadas serão apagados.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Limpar") { _, _ -> history(activity).delete(); render() }
            .show()
    }

    private fun explainNotifications() {
        AlertDialog.Builder(activity).setTitle("Notificar quando uma chamada é bloqueada?")
            .setMessage("Ao receber uma chamada, o app vai enviar uma notificação, você pode retornar a chamada ou permitir o número.")
            .setNegativeButton("Agora não", null)
            .setPositiveButton("Ativar") { _, _ -> enableNotifications() }
            .show()
    }

    private fun setNotify(on: Boolean) {
        prefs(activity).edit().putBoolean("notify", on).apply()
        render()
    }

    private fun enableNotifications() {
        setNotify(true)
        if (notificationsOn(activity)) return
        // Com o canal desligado, o pedido de permissão não mostraria nada.
        if (activity.getSystemService(NotificationManager::class.java).areNotificationsEnabled() && channelOff(activity)) {
            activity.open(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL))
            return
        }
        val permission = Manifest.permission.POST_NOTIFICATIONS
        // Depois de duas recusas o Android ignora o pedido; aí só resta a tela do sistema.
        if (Build.VERSION.SDK_INT >= 33 &&
            (activity.shouldShowRequestPermissionRationale(permission) || !prefs(activity).getBoolean("asked", false))) {
            prefs(activity).edit().putBoolean("asked", true).apply()
            activity.requestPermissions(arrayOf(permission), 2)
        } else activity.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))
    }

    fun prepareMenu(menu: Menu): Boolean {
        menu.clear()
        // O título vira a descrição do ícone (leitor de tela e toque longo).
        fun button(title: String, icon: Int, onClick: () -> Unit) {
            menu.add(title).setIcon(icon).setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_ALWAYS)
                .setOnMenuItemClickListener { onClick(); true }
        }
        if (isActive()) {
            if (System.currentTimeMillis() < pausedUntil(activity))
                button("Reativar bloqueio", R.drawable.ic_play) { setPausedUntil(0) }
            else button("Pausar bloqueio", R.drawable.ic_pause) { choosePause() }
        }
        if (notificationsOn(activity)) button("Desativar notificações", R.drawable.ic_bell) { setNotify(false) }
        else button("Ativar notificações", R.drawable.ic_bell_off) { explainNotifications() }
        if (history(activity).length() > 0)
            menu.add("Limpar histórico").setOnMenuItemClickListener { confirmClear(); true }
        return true
    }

    private fun numberList(items: ListAdapter, numbers: List<String>, empty: String) = FrameLayout(activity).apply {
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
        status = TextView(activity).apply {
            textSize = 20f
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        activate = Button(activity).apply {
            text = "Ativar bloqueio"
            setOnClickListener { requestRole(ROLE_ON_BUTTON) }
        }
        blockedItems = SimpleAdapter(activity, rows, android.R.layout.simple_list_item_2,
            arrayOf("number", "date"), intArrayOf(android.R.id.text1, android.R.id.text2))
        allowedItems = ArrayAdapter(activity, android.R.layout.simple_list_item_1, mutableListOf<String>())
        val blockedList = numberList(blockedItems, blockedNumbers, "Nenhuma chamada bloqueada.")
        val whitelist = numberList(allowedItems, allowedNumbers,
            "Nenhum número permitido. Toque em um número bloqueado para permitir.")
        val tabs = TabHost(activity, null).apply { // só este construtor carrega o layout padrão das abas
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TabWidget(context).apply { id = android.R.id.tabs })
                addView(FrameLayout(context).apply { id = android.R.id.tabcontent })
            })
            setup()
            addTab(newTabSpec("blocked").setIndicator("Bloqueados").setContent { blockedList })
            addTab(newTabSpec("allowed").setIndicator("Whitelist").setContent { whitelist })
        }
        activity.setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(status)
            addView(activate)
            addView(tabs)
        })
    }

    private fun render() {
        activity.invalidateOptionsMenu()
        val on = isActive()
        val file = history(activity)
        val calls = parseHistory(if (file.exists()) file.readLines() else emptyList())
        val until = pausedUntil(activity)
        val paused = System.currentTimeMillis() < until
        val allowed = allowed(activity)
        val shown = calls.take(HISTORY_SHOWN)
        status.text = when {
            !on -> "Bloqueio inativo"
            !paused -> "Bloqueio ativo · ${calls.size} bloqueadas"
            until == Long.MAX_VALUE -> "Bloqueio pausado"
            else -> "Bloqueio pausado até " + DateUtils.formatDateTime(activity, until,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
        }
        activate.visibility = if (on) View.GONE else View.VISIBLE
        blockedNumbers.clear()
        blockedNumbers.addAll(shown.map { it.second })
        rows.clear()
        rows.addAll(shown.map { (time, number) ->
            mapOf(
                "number" to display(number),
                "date" to DateUtils.formatDateTime(activity, time,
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
