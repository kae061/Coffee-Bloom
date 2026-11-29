package kg.coffeebloom.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import java.util.UUID

class UsualDrinkWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val store = (context.applicationContext as BloomApplication).store
        if (store.loaded) {
            render(context, manager, ids, store)
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                withTimeoutOrNull(5_000) { snapshotFlow { store.loaded }.first { it } }
                render(context, manager, ids, store)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        val edit = capabilities(context).edit()
        ids.forEach { edit.remove(it.toString()) }
        edit.apply()
    }

    companion object {
        internal const val ACTION_ORDER_USUAL = "kg.coffeebloom.app.action.ORDER_USUAL"
        private const val LINK_SCHEME = "coffeebloom-widget"
        private const val LINK_HOST = "usual"

        internal fun refresh(context: Context, store: BloomStore) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, UsualDrinkWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids, store)
        }

        internal fun consume(context: Context, intent: Intent?, store: BloomStore): Boolean {
            if (intent?.action != ACTION_ORDER_USUAL || !store.loaded) return false
            val link = intent.data ?: return false
            if (link.scheme != LINK_SCHEME || link.host != LINK_HOST || link.pathSegments.size != 2) return false
            val id = link.pathSegments[0].toIntOrNull() ?: return false
            val line = store.usualDrink ?: return false
            val expected = capabilityPrefix(store, line) + link.pathSegments[1]
            val preferences = capabilities(context)
            if (preferences.getString(id.toString(), null) != expected) return false

            preferences.edit().remove(id.toString()).apply()
            refresh(context, store)
            return true
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, store: BloomStore) {
            val line = store.usualDrink
            val alternative = store.designMode == UiDesignMode.EditorialAlt
            val prefix = line?.let { capabilityPrefix(store, it) }
            val preferences = capabilities(context)
            for (id in ids) {
                val key = id.toString()
                val previous = preferences.getString(key, null)
                val launch = Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                val pendingFlags = if (prefix != null) {
                    val capability = previous?.takeIf { it.startsWith(prefix) } ?: (prefix + UUID.randomUUID())
                    if (capability != previous) preferences.edit().putString(key, capability).apply()
                    val nonce = capability.removePrefix(prefix)
                    launch.action = ACTION_ORDER_USUAL
                    launch.data = Uri.Builder().scheme(LINK_SCHEME).authority(LINK_HOST)
                        .appendPath(key).appendPath(nonce).build()
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
                } else {
                    if (previous != null) preferences.edit().remove(key).apply()
                    PendingIntent.FLAG_IMMUTABLE
                }

                val views = RemoteViews(context.packageName, R.layout.usual_drink_widget)
                views.setImageViewResource(R.id.widget_background, if (alternative) {
                    R.drawable.usual_widget_surface_light
                } else {
                    R.drawable.usual_widget_surface_dark
                })
                views.setTextColor(R.id.widget_title, (if (alternative) AltStyle.Emerald else Accent).toArgb())
                views.setTextColor(R.id.widget_drink, (if (alternative) AltStyle.Ink else TextColor).toArgb())
                views.setTextColor(R.id.widget_details, (if (alternative) AltStyle.Muted else MutedText).toArgb())
                views.setTextColor(R.id.widget_action, (if (alternative) AltStyle.Emerald else Accent).toArgb())
                views.setTextViewText(R.id.widget_drink, line?.product?.name ?: context.getString(R.string.usual_widget_empty))
                views.setTextViewText(R.id.widget_details, line?.summary.orEmpty())
                views.setViewVisibility(R.id.widget_details, if (line == null) View.GONE else View.VISIBLE)
                views.setTextViewText(R.id.widget_action, if (line == null) {
                    context.getString(R.string.usual_widget_browse)
                } else {
                    context.getString(R.string.usual_widget_order, som(line.unitPrice))
                })
                views.setOnClickPendingIntent(R.id.widget_content, PendingIntent.getActivity(context, id, launch, pendingFlags))
                manager.updateAppWidget(id, views)
            }
        }

        private fun capabilities(context: Context) = context.getSharedPreferences("usual_drink_widget", Context.MODE_PRIVATE)

        // Bind the launcher action to the exact selection and account that rendered it.
        private fun capabilityPrefix(store: BloomStore, line: CartLine): String {
            val scope = "${store.data.phone.orEmpty()}\u0000${line.key}"
            val digest = MessageDigest.getInstance("SHA-256").digest(scope.toByteArray(Charsets.UTF_8))
            return android.util.Base64.encodeToString(digest, android.util.Base64.NO_WRAP) + ":"
        }
    }
}
