# You shall not pass

Gandalf is an Android call blocker that rejects incoming calls from numbers that are not in your contacts.

- No contacts permission: Android only hands the app calls from unknown numbers.
- Keeps a local history of blocked calls (the 500 most recent are listed); tap an entry to call back, save the contact or allow the number. The history can be cleared from the menu.
- Can be paused for 1, 8 or 24 hours, or until you turn it back on.
- Optional notification for each blocked call (off by default), with sound and buttons to call back or allow the number. It shows the number on the lock screen and needs the notification permission.
- When opened, checks GitHub for a new version and offers to download it. This is the only use of internet access.
- Hidden numbers still ring: Android does not hand them to the app.
- Outgoing calls are not affected.

Requires Android 10 or later.

## Install

No computer needed:

1. On your phone, download the `.apk` from the [latest release](https://github.com/macielvini/gandalf/releases/latest).
2. Open the file and, if asked, allow your browser to install unknown apps.
3. Tap **Install**. Play Protect may show a warning, since the app is not on the Play Store.
4. Open Gandalf and accept it as your caller ID and spam app. The screen should show "Bloqueio ativo" (blocking active). If you declined, tap **Ativar bloqueio**.

## Update

When the app says a new version is available, tap **Baixar**, download the `.apk` and open it. It installs over the current one and keeps your history.

## Exclude it from battery saving

Some phones restrict background apps, which can let unknown calls ring. If that happens, exclude Gandalf from battery optimization. Menu names vary between Android versions.

**Samsung (One UI)**

1. Settings > Apps > Gandalf > Battery > **Unrestricted**.
2. Settings > Battery > Background usage limits > **Never auto sleeping apps** > add Gandalf. On some versions, Battery is under "Battery and device care".

**Pixel, Motorola and stock Android**

- Settings > Apps > Gandalf > App battery usage > **Unrestricted**.

**Xiaomi, Redmi and POCO**

- Settings > Apps > Manage apps > Gandalf > Battery saver > **No restrictions**, and turn on **Autostart**.

**OnePlus, Oppo and Realme**

- Settings > Apps > Gandalf > Battery usage > **Allow background activity** (and **Allow auto launch**, if shown).

**Huawei and Honor**

- Settings > Battery > App launch > Gandalf > **Manage manually**, with all three options on.

For other brands, see [dontkillmyapp.com](https://dontkillmyapp.com).

## Development

```sh
./gradlew lintDebug testDebugUnitTest assembleDebug
```

Rules the code relies on:

- Never request `READ_CONTACTS`: the app would start blocking your contacts too.
- In `onScreenCall`, respond to the call before saving or notifying, so a failure there cannot stop the block.
- Never log phone numbers.
- Android does not let an app change the importance of an existing notification channel: to change it, use a new channel id.
