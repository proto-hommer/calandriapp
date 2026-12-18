package io.github.protohommer.meshpaper.whiplash

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Beta Whiplash: «modo chaleco», para llevar el teléfono en el pecho de noche o en marcha.
 * Pantalla siempre prendida, botones del mapa más grandes y todo en rojo (no encandila y no
 * arruina la visión nocturna).
 */
object Chaleco {
    private val _activo = MutableStateFlow(false)
    val activo: StateFlow<Boolean> = _activo
    private val _rojo = MutableStateFlow(true)
    /** Rojo de noche: se puede apagar para usar el chaleco de día. */
    val rojo: StateFlow<Boolean> = _rojo

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("whiplash", Context.MODE_PRIVATE)

    fun cargar(ctx: Context) {
        _activo.value = prefs(ctx).getBoolean("chaleco", false)
        _rojo.value = prefs(ctx).getBoolean("chaleco_rojo", true)
    }

    fun set(ctx: Context, on: Boolean) { _activo.value = on; prefs(ctx).edit().putBoolean("chaleco", on).apply() }
    fun setRojo(ctx: Context, on: Boolean) { _rojo.value = on; prefs(ctx).edit().putBoolean("chaleco_rojo", on).apply() }
}
