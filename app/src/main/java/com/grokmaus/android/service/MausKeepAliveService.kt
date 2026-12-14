package com.grokmaus.android.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.grokmaus.android.MausApplication
import com.grokmaus.android.data.ConnectionState
import com.grokmaus.android.data.ServerConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.sse.EventSource
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.random.Random

class MausKeepAliveService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentEventSource: EventSource? = null
    private var reconnectJob: Job? = null
    private var retryAttempt = 0
    private var networkAvailable = true
    private var activeConnection: ServerConnection? = null
    private val streamGeneration = AtomicLong(0L)

    private lateinit var connectivityManager: ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            networkAvailable = true
            retryAttempt = 0
            // Network returned or switched (Wi-Fi <-> 5G): re-establish idle SSE cleanly
            scope.launch {
                delay(400)
                connectStreamIfNeeded(forceReset = true)
            }
        }

        override fun onLost(network: Network) {
            val activeNet = connectivityManager.activeNetwork
            val caps = connectivityManager.getNetworkCapabilities(activeNet)
            networkAvailable = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            if (!networkAvailable) {
                // Zero battery burn while offline: pause retries until network comes back
                reconnectJob?.cancel()
                closeCurrentStream()
                val app = applicationContext as MausApplication
                app.repository.updateConnectionStatus(ConnectionState.DISCONNECTED, "网络已断开，等待恢复")
                updateForegroundNotification("网络已断开，恢复后自动重连")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        runCatching { connectivityManager.registerDefaultNetworkCallback(networkCallback) }

        val app = applicationContext as MausApplication
        val notification = app.notifier.buildKeepAliveNotification("准备连接...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                FOREGROUND_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(FOREGROUND_ID, notification)
        }

        scope.launch {
            app.repository.state.collectLatest { state ->
                val conn = state.activeConnection
                val shouldRun = state.keepAliveEnabled && conn != null && !conn.isDemo
                if (!state.keepAliveEnabled) {
                    closeCurrentStream()
                    stopSelf()
                    return@collectLatest
                }
                if (conn?.id != activeConnection?.id) {
                    activeConnection = conn
                    retryAttempt = 0
                    if (shouldRun) {
                        connectStreamIfNeeded(forceReset = true)
                    } else {
                        closeCurrentStream()
                        val msg = if (conn?.isDemo == true) "Demo 模式运行中" else "等待配对电脑端"
                        updateForegroundNotification(msg)
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        reconnectJob?.cancel()
        closeCurrentStream()
        scope.cancel()
        super.onDestroy()
    }

    private fun connectStreamIfNeeded(forceReset: Boolean) {
        val app = applicationContext as MausApplication
        val conn = app.repository.state.value.activeConnection
        if (conn == null || conn.isDemo || !networkAvailable) return
        if (!forceReset && currentEventSource != null) return

        reconnectJob?.cancel()
        closeCurrentStream()
        val gen = streamGeneration.incrementAndGet()

        val cursor = app.store.loadConnections().firstOrNull { it.id == conn.id }?.lastEventId
        app.repository.updateConnectionStatus(ConnectionState.CONNECTING, "正在连接 ${conn.name}...")
        updateForegroundNotification("正在连接 ${conn.name}...")

        currentEventSource = app.apiClient.openEventStream(
            conn = conn,
            lastEventId = cursor,
            onOpen = {
                if (gen != streamGeneration.get()) return@openEventStream
                retryAttempt = 0
                app.repository.updateConnectionStatus(ConnectionState.CONNECTED, "已连接 ${conn.name}")
                updateForegroundNotification("已连接 ${conn.name} · 等待审批与消息")
            },
            onEvent = { id, data ->
                if (gen != streamGeneration.get()) return@openEventStream
                app.repository.handleSseEvent(id, data)
            },
            onClosedOrFailure = { err ->
                if (gen != streamGeneration.get()) return@openEventStream
                currentEventSource = null
                if (!networkAvailable) return@openEventStream
                scheduleReconnect(err?.message)
            }
        )
    }

    private fun scheduleReconnect(reason: String?) {
        val app = applicationContext as MausApplication
        val conn = app.repository.state.value.activeConnection
        if (conn == null || conn.isDemo || !app.repository.state.value.keepAliveEnabled) return

        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val baseDelaySec = when (retryAttempt) {
                0 -> 2L
                1 -> 5L
                2 -> 10L
                3 -> 20L
                else -> 30L
            }
            retryAttempt = min(retryAttempt + 1, 10)
            val jitterMs = Random.nextLong(300L, 1500L)
            val status = if (reason.isNullOrBlank()) "连接断开，${baseDelaySec}秒后重连" else "重连中：$reason"
            app.repository.updateConnectionStatus(ConnectionState.CONNECTING, status)
            updateForegroundNotification(status)
            delay(baseDelaySec * 1000L + jitterMs)
            connectStreamIfNeeded(forceReset = true)
        }
    }

    private fun closeCurrentStream() {
        streamGeneration.incrementAndGet()
        runCatching { currentEventSource?.cancel() }
        currentEventSource = null
    }

    private fun updateForegroundNotification(@Suppress("UNUSED_PARAMETER") statusText: String) {
        // Keep-alive notification is submitted once at startForeground() with DEFERRED + dismissible flags;
        // do not re-post on reconnect/network changes so dismissed notifications stay hidden.
    }

    companion object {
        private const val TAG = "MausKeepAliveService"
        private const val FOREGROUND_ID = 1001

        fun startIfNeeded(context: Context) {
            val app = context.applicationContext as MausApplication
            val state = app.repository.state.value
            if (!state.keepAliveEnabled) return
            val intent = Intent(context, MausKeepAliveService::class.java)
            runCatching {
                context.startForegroundService(intent)
            }.onFailure {
                Log.w(TAG, "Unable to start foreground service: ${it.message}")
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MausKeepAliveService::class.java))
        }
    }
}
