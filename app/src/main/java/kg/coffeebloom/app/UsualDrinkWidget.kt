package kg.coffeebloom.app

import kg.coffeebloom.app.data.BloomRepository
import kg.coffeebloom.app.ui.AltStyle
import kg.coffeebloom.app.ui.bloomColors

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kg.coffeebloom.app.data.BloomPreferences
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import java.util.UUID

@AndroidEntryPoint
class UsualDrinkWidget : AppWidgetProvider() {
    @Inject internal lateinit var repository: BloomRepository
    @Inject internal lateinit var preferences: BloomPreferences
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                val snapshot = withTimeoutOrNull(5_000) {
                    val data = repository.initialize()
                    val line = if (data.phone == null) data.guestUsualDrink else data.customer?.usualDrink
                    Triple(data.phone, line, preferences.settings.first().designMode)
                }
                if (snapshot != null) render(context, manager, ids, snapshot.first, snapshot.second, snapshot.third)
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { render(context, manager, ids, null, null, UiDesignMode.EditorialAlt) }
            finally {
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

        internal fun refresh(context: Context, phone: String?, line: CartLine?, designMode: UiDesignMode) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, UsualDrinkWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids, phone, line, designMode)
        }

        internal fun consume(context: Context, intent: Intent?, phone: String?, line: CartLine?, designMode: UiDesignMode): Boolean {
            if (intent?.action != ACTION_ORDER_USUAL) return false
            val link = intent.data ?: return false
            if (link.scheme != LINK_SCHEME || link.host != LINK_HOST || link.pathSegments.size != 2) return false
            val id = link.pathSegments[0].toIntOrNull() ?: return false
            if (line == null) return false
            val expected = capabilityPrefix(phone, line) + link.pathSegments[1]
            val preferences = capabilities(context)
            if (preferences.getString(id.toString(), null) != expected) return false

            preferences.edit().remove(id.toString()).apply()
            refresh(context, phone, line, designMode)
            return true
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, phone: String?, line: CartLine?, designMode: UiDesignMode) {
            val alternative = designMode == UiDesignMode.EditorialAlt
            val prefix = line?.let { capabilityPrefix(phone, it) }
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
                views.setTextColor(R.id.widget_title, (if (alternative) AltStyle.Emerald else bloomColors.primary).toArgb())
                views.setTextColor(R.id.widget_drink, (if (alternative) AltStyle.Ink else bloomColors.onSurface).toArgb())
                views.setTextColor(R.id.widget_details, (if (alternative) AltStyle.Muted else bloomColors.onSurfaceVariant).toArgb())
                views.setTextColor(R.id.widget_action, (if (alternative) AltStyle.Emerald else bloomColors.primary).toArgb())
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
        private fun capabilityPrefix(phone: String?, line: CartLine): String {
            val scope = "${phone.orEmpty()}\u0000${line.key}"
            val digest = MessageDigest.getInstance("SHA-256").digest(scope.toByteArray(Charsets.UTF_8))
            return android.util.Base64.encodeToString(digest, android.util.Base64.NO_WRAP) + ":"
        }
    }
}
