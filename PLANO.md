# Gandalf: bloqueador de chamadas para Android

App de uso pessoal que rejeita chamadas de números que não estão nos contatos.

**Status em 2026-12-29:** instalado e ativo no Galaxy S25 Ultra (SM-S938B, Android 17). Faltam o bloqueio nativo de números ocultos (não confirmado) e os testes de reinício, tela apagada e número oculto da fase 5.

## Decisões tomadas

- **API:** `CallScreeningService` com a função `ROLE_CALL_SCREENING` (Android 10+, `minSdk 29`).
- **Não pedir `READ_CONTACTS`.** Sem ela, o Android não repassa ao app as chamadas de contatos, então o app rejeita toda chamada *recebida* que chegar ao serviço. Pedir essa permissão quebraria a lógica: os contatos também seriam bloqueados.
- **Chamadas feitas também passam pelo serviço**, por isso é preciso checar `callDirection`.
- **Números ocultos não são repassados ao app.** Usar a opção nativa do app Telefone (bloquear desconhecidos/privados). Ver o plano B no fim.
- **Instalar via `adb` (USB).** Desde 30/09/2026 há verificação de desenvolvedor no Brasil. O `adb` é isento; sobre APK instalado por fora da loja, a documentação do Google se contradiz.
- **Sem bibliotecas externas, sem Android Studio, sem Play Store.**
- **Fora do escopo:** lista de exceções, agendamento, tela de configuração, ícone próprio. Para liberar alguém, basta salvar nos contatos.

## Ambiente verificado

- Ubuntu 26.04, 288 GB livres, usuário já no grupo `plugdev`.
- JDK pelo SDKMAN: 25.0.4 (padrão), 21.0.10-amzn, 17.0.16-amzn. Usar o 21 no projeto, sem mudar o padrão.
- Gradle 9.2.0 global, antigo para o plugin do Android. Usar wrapper com 9.6.0.
- Android SDK e `adb`: não instalados.

Versões, segundo a documentação oficial: Android Gradle Plugin 9.5 (exige Gradle 9.6.0+ e JDK 17+, build-tools 36.0.0, suporta até a API 37). As correções listadas vão até a 9.5.3; confirmar o número exato no Maven do Google ao criar o projeto.

## Fase 1: ambiente

- [x] Baixar o command-line tools para Linux (link em https://developer.android.com/studio, fim da página) e conferir o SHA-256 publicado. (Sem SHA-256 publicado; SHA-1 e tamanho conferidos com `repository2-3.xml`.)
- [x] Extrair de modo que exista `~/Android/Sdk/cmdline-tools/latest/bin/sdkmanager`.
- [x] **Usuário:** aceitar as licenças com `~/Android/Sdk/cmdline-tools/latest/bin/sdkmanager --licenses`. (Passo extinto: o `sdkmanager` foi substituído por `android sdk install`.)
- [x] Instalar `platform-tools`, `platforms;android-36` e `build-tools;36.0.0`.

**Pronto quando:** `~/Android/Sdk/platform-tools/adb version` responder.

## Fase 2: projeto

- [x] Gerar o wrapper **antes** de criar os arquivos de build: `gradle init` não é necessário, basta um `settings.gradle.kts` vazio e `gradle wrapper --gradle-version 9.6.0`.
- [x] `local.properties` com `sdk.dir=/home/vini/Android/Sdk`.
- [x] Configuração do Gradle: `minSdk 29`, `compileSdk 36`, `targetSdk 36`. O AGP 9 já inclui suporte a Kotlin; não aplicar o plugin `org.jetbrains.kotlin.android`.
- [x] Manifesto e um arquivo Kotlin com serviço e tela.
- [x] Compilar com `JAVA_HOME=~/.sdkman/candidates/java/21.0.10-amzn ./gradlew assembleDebug`.

**Pronto quando:** existir `app/build/outputs/apk/debug/app-debug.apk`.

Código de partida (ainda não compilado):

```kotlin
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
```

```xml
<service android:name=".Screener" android:exported="true"
    android:permission="android.permission.BIND_SCREENING_SERVICE">
    <intent-filter><action android:name="android.telecom.CallScreeningService"/></intent-filter>
</service>
```

## Fase 3: celular (usuário)

- [x] Informar marca e modelo, e confirmar Android 10 ou superior.
- [x] Tocar 7 vezes em "Número da versão" (Configurações > Sobre o telefone).
- [x] Ativar a Depuração USB, conectar o cabo e autorizar o computador.
- [ ] Ativar no app Telefone o bloqueio de números ocultos/privados, se existir.

**Pronto quando:** `adb devices` mostrar `device`. Se não mostrar: `sudo apt install android-sdk-platform-tools-common` e reconectar.

## Fase 4: instalação

- [x] `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- [x] **Usuário:** abrir o app e aceitá-lo como filtro de chamadas. Ele substitui Truecaller ou similar nessa função.

**Pronto quando:** a tela mostrar "Bloqueio ativo".

## Fase 5: testes

Precisa de um segundo telefone; adicionar e remover o número dele dos contatos. Acompanhar com `adb logcat -s Gandalf`.

| Cenário | Esperado | Resultado |
|---|---|---|
| Número fora dos contatos | Rejeitada, sem tocar, registrada no histórico | OK (relatado em 29/12) |
| Número nos contatos | Toca | OK (relatado em 29/12) |
| Contato salvo sem DDD ou sem +55 | Toca (caso com mais risco de erro) | OK (relatado em 29/12) |
| Ligar para um número fora dos contatos | Completa normalmente | OK (relatado em 29/12) |
| Fora dos contatos, após reiniciar o celular | Rejeitada | |
| Fora dos contatos, após horas com a tela apagada | Rejeitada | |
| Número oculto, com bloqueio nativo ativo | Rejeitada pelo sistema | |

## Fase 6: uso real

- [ ] Usar por uma semana e conferir as bloqueadas no histórico.
- O app tem 5 segundos para responder; depois disso o Android ignora a resposta. Se acontecer, tirar o app da economia de bateria.
- Para desligar: trocar o filtro nos apps padrão do Android ou desinstalar.

## Limitações conhecidas

- Entregadores, hospitais, bancos e escolas fora dos contatos também são bloqueados.
- Chamadas de WhatsApp e Telegram não passam por essa API.
- Só um app por vez pode ser o filtro de chamadas.

## Plano B para números ocultos

Só se o celular não tiver a opção nativa ou ela falhar no teste. Um receptor de `PHONE_STATE` detecta o toque sem número e chama `TelecomManager.endCall()`.

- Exige `READ_PHONE_STATE`, `READ_CALL_LOG` e `ANSWER_PHONE_CALLS`.
- Pode tocar por um instante antes de desligar.
- `endCall()` está obsoleto desde o Android 10. Funcionamento não verificado; testar no aparelho.

## Fontes

- https://developer.android.com/reference/android/telecom/CallScreeningService
- https://developer.android.com/developer-verification
- https://developer.android.com/build/releases/gradle-plugin
