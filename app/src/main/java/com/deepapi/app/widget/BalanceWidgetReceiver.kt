package com.deepapi.app.widget

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import com.deepapi.app.DeepSeekApi
import com.deepapi.app.MainActivity
import com.deepapi.app.PreferencesManager
import com.deepapi.app.R
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class BalanceWidgetReceiver : AppWidgetProvider() {

    companion object {
        const val ACTION_REFRESH = "com.deepapi.app.ACTION_REFRESH_BALANCE"
        private const val TAG = "BalanceWidget"
        private const val CHANNEL_ID = "balance_warning"
        private const val NOTIFY_ID = 1001
        private val executor = Executors.newSingleThreadExecutor()
        private val mainHandler = Handler(Looper.getMainLooper())
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Log.d(TAG, ">>> onUpdate 被触发，widgetIds=${appWidgetIds.contentToString()}")
        createNotificationChannel(context)
        for (widgetId in appWidgetIds) {
            Log.d(TAG, "onUpdate -> 开始更新 widgetId=$widgetId")
            updateWidgetAsync(context, appWidgetManager, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        Log.d(TAG, ">>> onReceive 收到广播，action=${intent.action}")
        if (intent.action == ACTION_REFRESH) {
            Log.d(TAG, "onReceive: 匹配到 ACTION_REFRESH，准备查询所有小组件实例")
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val widgetIds = appWidgetManager.getAppWidgetIds(
                android.content.ComponentName(context, BalanceWidgetReceiver::class.java)
            )
            Log.d(TAG, "onReceive: 当前已添加的小组件数量=${widgetIds.size}，IDs=${widgetIds.contentToString()}")
            if (widgetIds.isEmpty()) {
                Log.w(TAG, "onReceive: 没有找到任何已添加的小组件，广播将被忽略")
            }
            for (id in widgetIds) {
                Log.d(TAG, "onReceive -> 开始更新小组件 widgetId=$id")
                updateWidgetAsync(context, appWidgetManager, id)
            }
        } else {
            Log.d(TAG, "onReceive: 广播 action 不匹配，忽略 (期望=$ACTION_REFRESH, 实际=${intent.action})")
        }
    }

    private fun updateWidgetAsync(context: Context, appWidgetManager: AppWidgetManager, widgetId: Int) {
        Log.d(TAG, "━━━ updateWidgetAsync 开始 ━━━  widgetId=$widgetId")
        val views = RemoteViews(context.packageName, R.layout.widget_balance)

        // 设置点击：点击整个小组件打开 APP
        val openIntent = PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        views.setOnClickPendingIntent(R.id.widget_root, openIntent)

        // 获取当前月份
        val now = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val year = now.get(Calendar.YEAR)
        val month = now.get(Calendar.MONTH) + 1
        Log.d(TAG, "updateWidgetAsync: 当前UTC年月 year=$year month=$month")

        // 先显示默认文字（含当前月份）
        Log.d(TAG, "updateWidgetAsync: 设置默认加载状态（显示'加载中'）")
        showDefaultState(views, month)
        appWidgetManager.updateAppWidget(widgetId, views)
        Log.d(TAG, "updateWidgetAsync: 默认状态已推送到小组件 widgetId=$widgetId")

        // 在后台线程加载数据
        executor.execute {
            Log.d(TAG, "updateWidgetAsync: 后台线程开始执行数据加载 (widgetId=$widgetId)")
            runBlocking {
            try {
                val prefs = PreferencesManager(context)
                val apiKey = prefs.apiKey.first()
                val warnThreshold = prefs.balanceWarnThreshold.first()
                Log.d(TAG, "updateWidgetAsync: 读取到 API Key ${if (apiKey.isNotBlank()) "已配置(${apiKey.take(8)}...)" else "为空"}, 预警阈值=$warnThreshold")

                if (apiKey.isBlank()) {
                    Log.w(TAG, "updateWidgetAsync: API Key 为空，提示用户配置 (widgetId=$widgetId)")
                    mainHandler.post {
                        views.setTextViewText(R.id.widget_balance, "请配置")
                        appWidgetManager.updateAppWidget(widgetId, views)
                        Log.d(TAG, "updateWidgetAsync: 已推送'请配置'到小组件 widgetId=$widgetId")
                    }
                    return@runBlocking
                }

                val client = OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(10, TimeUnit.SECONDS)
                    .addInterceptor { chain ->
                        chain.proceed(chain.request().newBuilder()
                            .addHeader("Authorization", "Bearer $apiKey")
                            .build())
                    }.build()
                val retrofit = Retrofit.Builder()
                    .baseUrl("https://api.deepseek.com/")
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build()
                val api = retrofit.create(DeepSeekApi::class.java)

                // 查询余额
                var amount = "--"
                var balanceVal = -1.0
                try {
                    Log.d(TAG, "updateWidgetAsync: 开始请求余额API (widgetId=$widgetId)")
                    val balResp = api.getBalance()
                    Log.d(TAG, "updateWidgetAsync: 余额API响应 code=${balResp.code()}, isSuccessful=${balResp.isSuccessful}")
                    if (balResp.isSuccessful && balResp.body()?.isAvailable == true) {
                        val info = balResp.body()!!.balanceInfos?.firstOrNull()
                        amount = info?.totalBalance ?: "--"
                        try { balanceVal = amount.toDouble() } catch (_: Exception) {}
                        Log.d(TAG, "updateWidgetAsync: 余额获取成功, amount=$amount, balanceVal=$balanceVal (widgetId=$widgetId)")
                    } else {
                        Log.w(TAG, "updateWidgetAsync: 余额接口返回异常 code=${balResp.code()}, body=${balResp.body()}, isAvailable=${balResp.body()?.isAvailable} (widgetId=$widgetId)")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "updateWidgetAsync: 余额接口调用失败 (widgetId=$widgetId)", e)
                }

                // 余额预警
                if (balanceVal > 0 && balanceVal <= warnThreshold.toDouble()) {
                    Log.w(TAG, "updateWidgetAsync: 余额低于预警阈值! balance=$balanceVal, threshold=$warnThreshold")
                    mainHandler.post {
                        sendLowBalanceNotification(context, amount)
                    }
                }

                // 月度消费 / Token用量 暂无公开API，保持 "--"
                val timeStr = "更新 ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())}"
                Log.d(TAG, "updateWidgetAsync: 准备更新UI timeStr=$timeStr, amount=$amount (widgetId=$widgetId)")

                mainHandler.post {
                    Log.d(TAG, "updateWidgetAsync: mainHandler.post -> 开始推送UI到小组件 (widgetId=$widgetId)")
                    views.setTextViewText(R.id.widget_balance, "¥$amount")
                    views.setTextViewText(R.id.widget_time, timeStr)
                    views.setTextViewText(R.id.widget_month_label, "${month}月消费")
                    views.setTextViewText(R.id.widget_token_label, "Token")
                    views.setTextViewText(R.id.widget_monthly_cost, "--")
                    views.setTextViewText(R.id.widget_total_tokens, "--")
                    appWidgetManager.updateAppWidget(widgetId, views)
                    Log.d(TAG, "updateWidgetAsync: ✅ 小组件UI更新完成! widgetId=$widgetId, time=$timeStr, balance=¥$amount")
                }

            } catch (e: Exception) {
                Log.e(TAG, "updateWidgetAsync: 小组件数据加载整体失败 (widgetId=$widgetId)", e)
                mainHandler.post {
                    views.setTextViewText(R.id.widget_balance, "加载失败")
                    views.setTextViewText(R.id.widget_time, "更新 --:--")
                    appWidgetManager.updateAppWidget(widgetId, views)
                    Log.d(TAG, "updateWidgetAsync: 已推送'加载失败'到小组件 widgetId=$widgetId")
                }
            }
            }
        }
    }

    private fun showDefaultState(views: RemoteViews, month: Int) {
        views.setTextViewText(R.id.widget_balance, "加载中")
        views.setTextViewText(R.id.widget_time, "更新 --:--")
        views.setTextViewText(R.id.widget_month_label, "${month}月消费")
        views.setTextViewText(R.id.widget_token_label, "Token")
        views.setTextViewText(R.id.widget_monthly_cost, "--")
        views.setTextViewText(R.id.widget_total_tokens, "--")
    }

    // ========== 通知相关 ==========

    private fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "余额预警", NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "当余额低于设定阈值时推送通知"
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun sendLowBalanceNotification(context: Context, amount: String) {
        val intent = Intent(context, MainActivity::class.java)
        val pending = PendingIntent.getActivity(context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("DeepSeek 余额不足")
            .setContentText("当前余额仅剩 ¥$amount，请尽快充值！")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFY_ID, notification)
    }
}
