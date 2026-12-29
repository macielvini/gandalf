# Gandalf v2: histórico de bloqueadas e ícone

Complementa o `PLANO.md` (v1, instalada e funcionando no Galaxy S25 Ultra, Android 17). Ambiente, comandos de build e instalação são os mesmos.

**Status em 2026-12-29:** implementada, compilada e instalada por cima da v1 (função de filtro mantida). Faltam os testes da fase 3 e conferir a tela e o ícone no aparelho.

## O que entra

1. **Histórico:** lista das chamadas que o app bloqueou, com número e data. Tocar num item abre o discador com o número, para retornar ou salvar nos contatos.
2. **Ícone do app:** Gandalf em fundo vermelho, imagem escolhida pelo usuário. Já preparada em `icone/res`.

**A interface continua simples:** uma linha de status e a lista. O tema Gandalf fica só no ícone.

## Decisões

- **O app grava o próprio histórico**, num arquivo de texto privado (`filesDir/blocked.tsv`, uma linha por chamada: horário e número).
  - Não exige nenhuma permissão nova. Não adicionar `READ_CONTACTS`: quebraria o bloqueio (ver `PLANO.md`).
  - A alternativa seria ler o histórico do Android com `READ_CALL_LOG`. Traria as bloqueadas antigas, mas exige permissão sensível. Descartada.
  - Consequência: a lista começa vazia e só mostra bloqueios feitos a partir da v2. Os anteriores continuam no app Telefone.
- **Responder à chamada antes de gravar.** Falha ao gravar não pode impedir o bloqueio nem derrubar o serviço.
- **Os números ficam só no aparelho.** `allowBackup="false"` já está no manifesto; não escrever números no logcat.
- **Sem banco de dados e sem bibliotecas.** O arquivo é lido inteiro ao abrir a tela; com cerca de 30 bytes por chamada, isso aguenta milhares de registros.
- **Ícone a partir de `~/Downloads/gandalf.png`**, fornecido pelo usuário. Para uso pessoal basta; antes de publicar, conferir a licença da imagem e o uso do nome Gandalf.
- **Manter `applicationId` e a chave de debug**, para atualizar por cima sem perder o histórico nem a função de filtro.

**Fora do escopo:** busca, agrupamento de repetidas, limpar histórico, notificação a cada bloqueio, desbloquear pelo app (basta salvar nos contatos).

## Fase 0: ponto de retorno

O projeto não está no git; a v1 funcionando não tem cópia.

- [x] Esperar a outra sessão terminar a v1.
- [x] `.gitignore` com `.gradle/`, `.kotlin/`, `build/`, `local.properties`.
- [x] `git init` e commit da v1.

## Fase 1: histórico

- [x] Gravar em `Screener.onScreenCall`, depois de `respondToCall`.
- [x] Trocar o `TextView` da `MainActivity` por uma linha de status e `ListView`, com a mais recente no topo.
- [x] Tocar no item abre o discador com `ACTION_DIAL` (não precisa de permissão e não liga sozinho).
- [x] Tema `@android:style/Theme.DeviceDefault.DayNight` e `fitsSystemWindows`, para seguir o modo escuro e não ficar sob a barra de status.

Código de partida (versão final em `Gandalf.kt`):

```kotlin
// ponytail: arquivo texto lido inteiro; trocar por SQLite se um dia precisar de busca
fun history(c: Context) = File(c.filesDir, "blocked.tsv")

// Em Screener.onScreenCall, depois de respondToCall:
if (block) try {
    history(this).appendText("${System.currentTimeMillis()}\t${call.handle?.schemeSpecificPart.orEmpty()}\n")
} catch (e: IOException) {
    Log.e("Gandalf", "falha ao gravar histórico", e)
}

// Em MainActivity.onResume:
val file = history(this)
val calls = (if (file.exists()) file.readLines() else emptyList()).asReversed().mapNotNull {
    val (time, number) = it.split('\t').takeIf { p -> p.size == 2 } ?: return@mapNotNull null
    (time.toLongOrNull() ?: return@mapNotNull null) to number
}
val rows = calls.map { (time, number) -> mapOf(
    "number" to (PhoneNumberUtils.formatNumber(number, "BR") ?: number),
    "date" to DateUtils.formatDateTime(this, time,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)) }
val list = ListView(this).apply {
    adapter = SimpleAdapter(this@MainActivity, rows, android.R.layout.simple_list_item_2,
        arrayOf("number", "date"), intArrayOf(android.R.id.text1, android.R.id.text2))
    setOnItemClickListener { _, _, i, _ ->
        startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", calls[i].second, null)))
    }
}
```

Linha de status: "Bloqueio ativo · 12 bloqueadas" ou "Bloqueio inativo". Sem botões: o app já pede a função de filtro ao abrir, como na v1.

**Pronto quando:** uma chamada bloqueada aparecer no topo ao abrir o app.

## Fase 2: ícone

- [x] Imagem escolhida e preparada: cantos brancos viraram transparentes, fundo `#FF4155`, figura reposicionada para o recorte do Android não cortar o chapéu. Recursos validados com `aapt2`.
- [x] Mover para o app: `mkdir -p app/src/main/res && mv icone/res/* app/src/main/res/ && rm -r icone`.
- [x] Adicionar `android:icon="@mipmap/ic_launcher"` à tag `<application>` do manifesto.

**Pronto quando:** o ícone aparecer inteiro na tela inicial do celular.

## Fase 3: instalar e testar

- [x] `assembleDebug` e `adb install -r` (sem desinstalar a v1).

| Cenário | Esperado | Resultado |
|---|---|---|
| Abrir logo após atualizar | "Bloqueio ativo", lista vazia, sem pedir a função de novo | |
| Número fora dos contatos | Rejeitada e no topo da lista, com número e hora certos | |
| Número nos contatos | Toca e **não** aparece na lista | |
| Ligar para número fora dos contatos | Completa e **não** aparece na lista | |
| Tocar num item | Abre o discador com o número, sem ligar | |
| Fechar o app, receber bloqueio, abrir | Chamada está na lista | |
| Reiniciar e desbloquear a tela | Histórico mantido e bloqueio funcionando | |
| Modo claro e escuro | Texto legível, nada sob a barra de status | |

Testar o reinício **depois** de desbloquear a tela. Antes do primeiro desbloqueio, o serviço provavelmente ainda não roda e as chamadas podem tocar (não verificado).

## Pendências da v1

- Bloqueio nativo de números ocultos.
- Testes de reinício, tela apagada por horas e número oculto. O de reinício pode ser feito junto com a v2.
