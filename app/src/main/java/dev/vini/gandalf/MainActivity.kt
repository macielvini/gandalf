package dev.vini.gandalf

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Menu

// Só liga o ciclo de vida à tela; a lógica fica em MainScreen.
class MainActivity : Activity() {
    private val screen = MainScreen(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screen.create(firstStart = savedInstanceState == null)
    }

    override fun onResume() {
        super.onResume()
        screen.resume()
    }

    override fun onPause() {
        screen.pause()
        super.onPause()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) =
        screen.onResult(requestCode, resultCode)

    override fun onPrepareOptionsMenu(menu: Menu) = screen.prepareMenu(menu)
}
