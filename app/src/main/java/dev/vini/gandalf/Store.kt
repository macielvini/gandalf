package dev.vini.gandalf

import android.content.Context
import android.telephony.PhoneNumberUtils
import java.io.File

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

// Linhas "horário<TAB>número", da mais nova para a mais antiga; linhas quebradas são ignoradas.
fun parseHistory(lines: List<String>): List<Pair<Long, String>> = lines.asReversed().mapNotNull {
    val (time, number) = it.split('\t').takeIf { p -> p.size == 2 } ?: return@mapNotNull null
    (time.toLongOrNull() ?: return@mapNotNull null) to number
}

// Redesenha a tela, se estiver aberta. Serviço, receiver e tela rodam na mesma thread principal.
var refresh: (() -> Unit)? = null
