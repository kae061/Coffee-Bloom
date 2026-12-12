package kg.coffeebloom.app

import kg.coffeebloom.app.ui.Quiet
import kg.coffeebloom.app.ui.SectionTitle
import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val ORDER_CHANNEL = "bloom-order-updates"
internal const val PILOT_NOTIFICATION_ORDER = "bloom_order"

@Composable
internal fun PilotFirebaseActions(
    onIdToken: suspend (String) -> Unit,
    onPushToken: suspend (String) -> Unit,
    onWallet: (suspend () -> String)? = null,
    onBalance: (suspend () -> Int)? = null
) {
    val context = LocalContext.current
    val firebase = remember(context) { FirebaseApp.getApps(context).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME } }
    val activity = context.findActivity()
    if (firebase == null || activity == null) return
    val auth = remember(firebase) { FirebaseAuth.getInstance(firebase) }
    val scope = rememberCoroutineScope()
    var phone by rememberSaveable { mutableStateOf("") }
    var verification by rememberSaveable { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun exchange(token: String) {
        scope.launch {
            try {
                onIdToken(token)
                message = "Номер подтверждён"
                verification = null
                code = ""
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Сервер не принял вход. Проверь текущий заказ и настройки сервера."
            } finally {
                busy = false
            }
        }
    }

    fun verify(credential: PhoneAuthCredential) {
        busy = true
        auth.signInWithCredential(credential).addOnCompleteListener(activity) { signed ->
            if (!signed.isSuccessful) {
                busy = false
                message = "Код не подтверждён. Проверь цифры и попробуй ещё раз."
                return@addOnCompleteListener
            }
            val user = signed.result.user
            if (user == null) {
                busy = false
                message = "Подтверждение номера не завершилось."
            } else {
                user.getIdToken(true).addOnCompleteListener(activity) { idToken ->
                    val token = if (idToken.isSuccessful) idToken.result.token else null
                    if (token == null) {
                        busy = false
                        message = "Не удалось получить подтверждение номера."
                    } else exchange(token)
                }
            }
        }
    }

    fun registerPush() {
        FirebaseMessaging.getInstance().token.addOnCompleteListener(activity) { request ->
            val token = if (request.isSuccessful) request.result else null
            if (token == null) {
                message = "Устройство пока не получило адрес для уведомлений."
                return@addOnCompleteListener
            }
            scope.launch {
                try {
                    onPushToken(token)
                    message = "Уведомления о готовности включены"
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    message = "Сервер не подключил уведомления."
                }
            }
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) registerPush() else message = "Разрешить уведомления можно в настройках Android."
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Вход по SMS и уведомления")
        val verificationId = verification
        if (verificationId == null) {
            OutlinedTextField(phone, { phone = it.take(25) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Номер телефона") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            TextButton(onClick = {
                val number = normalizePhone(phone) ?: return@TextButton
                busy = true
                val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                    override fun onVerificationCompleted(credential: PhoneAuthCredential) = verify(credential)
                    override fun onVerificationFailed(error: FirebaseException) {
                        busy = false
                        message = "SMS не отправилось. Проверь номер или повтори позже."
                    }
                    override fun onCodeSent(id: String, resend: PhoneAuthProvider.ForceResendingToken) {
                        verification = id
                        busy = false
                        message = "Введи код из SMS"
                    }
                }
                PhoneAuthProvider.verifyPhoneNumber(PhoneAuthOptions.newBuilder(auth)
                    .setPhoneNumber(number).setTimeout(60L, TimeUnit.SECONDS)
                    .setActivity(activity).setCallbacks(callbacks).build())
            }, enabled = !busy && normalizePhone(phone) != null) { Text("Получить SMS") }
        } else {
            OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(),
                singleLine = true, label = { Text("Код из SMS") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            TextButton({ verify(PhoneAuthProvider.getCredential(verificationId, code)) }, enabled = !busy && code.length == 6) {
                Text("Подтвердить номер")
            }
            TextButton({ verification = null; code = "" }, enabled = !busy) { Text("Изменить номер") }
        }
        TextButton({
            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else registerPush()
        }) { Text("Уведомить о готовности") }
        if (onBalance != null) TextButton({
            scope.launch {
                try {
                    message = "Баллы Coffee Bloom · ${onBalance()}"
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    message = "Для просмотра баллов сначала подтверди номер."
                }
            }
        }) { Text("Мои баллы") }
        if (onWallet != null) TextButton({
            scope.launch {
                try {
                    val uri = Uri.parse(onWallet())
                    require(uri.scheme == "https" && uri.host == "pay.google.com" && uri.path?.startsWith("/gp/v/save/") == true)
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    message = "Карта пока недоступна. Подтверди номер телефона и проверь подключение."
                }
            }
        }) { Text("Добавить карту в Google Wallet") }
        message?.let { Quiet(it) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class PilotMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val order = message.data[PILOT_NOTIFICATION_ORDER]
            ?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{12,64}")) } ?: return
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(ORDER_CHANNEL, "Готовность заказа", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val intent = Intent(this, MainActivity::class.java).putExtra(PILOT_NOTIFICATION_ORDER, order)
        val launch = PendingIntent.getActivity(this, order.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(this, ORDER_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Заказ готов")
            .setContentText("Coffee Bloom ждёт тебя на стойке")
            .setContentIntent(launch)
            .setAutoCancel(true)
            .build()
        notifications.notify(order.hashCode(), notification)
    }
}
