package com.sawan.cutiee

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import kotlin.math.abs

/**
 * Safely manages the system-wide floating animated cat overlay via WindowManager.
 * - Always verifies Settings.canDrawOverlays(context) before adding the view.
 * - Supports smooth draggable positioning clamped to screen bounds and saved across sessions.
 * - Tap opens MainActivity; long-press lets the user put Cutiee back to SLEEP quickly.
 * - Plays sleep animation before removing the view on "So jao".
 */
class FloatingCatOverlayManager(
    private val context: Context,
    private val onLongPressSleep: () -> Unit
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = context.getSharedPreferences("cutiee_overlay_prefs", Context.MODE_PRIVATE)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var catView: FloatingCatView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isShowing = false
    private var isDismissing = false

    companion object {
        private const val TAG = "FloatingCatOverlay"
        private const val KEY_X = "overlay_x"
        private const val KEY_Y = "overlay_y"
        private const val OVERLAY_SIZE_DP = 136
    }

    fun canDrawOverlays(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
    }

    fun show(initialMood: FloatingCatView.CatMood = FloatingCatView.CatMood.WAKE): Boolean {
        if (!canDrawOverlays()) {
            Log.w(TAG, "SYSTEM_ALERT_WINDOW permission not granted; overlay not shown.")
            CutieeRuntimeState.update {
                it.copy(
                    overlayPermissionGranted = false,
                    overlayVisible = false
                )
            }
            return false
        }

        mainHandler.post {
            showInternal(initialMood)
        }
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showInternal(initialMood: FloatingCatView.CatMood) {
        if (!canDrawOverlays()) return
        isDismissing = false

        val existing = catView
        if (isShowing && existing != null) {
            existing.setMood(initialMood)
            return
        }

        val density = context.resources.displayMetrics.density
        val sizePx = (OVERLAY_SIZE_DP * density).toInt()
        val screenW = context.resources.displayMetrics.widthPixels
        val screenH = context.resources.displayMetrics.heightPixels

        val defaultX = (screenW - sizePx - (16 * density).toInt()).coerceAtLeast(0)
        val defaultY = (screenH / 3).coerceIn(0, (screenH - sizePx).coerceAtLeast(0))
        val savedX = prefs.getInt(KEY_X, defaultX).coerceIn(0, (screenW - sizePx).coerceAtLeast(0))
        val savedY = prefs.getInt(KEY_Y, defaultY).coerceIn(0, (screenH - sizePx).coerceAtLeast(0))

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // Purely transparent floating window sized tightly around the cat (not full-screen opaque)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            dimAmount = 0f
            x = savedX
            y = savedY
        }

        val view = FloatingCatView(context).apply {
            setMood(initialMood)
        }

        // Draggable touch handler: drag anywhere, tap to open MainActivity, long-press to sleep
        view.setOnTouchListener(object : android.view.View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var downRawX = 0f
            private var downRawY = 0f
            private var dragged = false
            private var longPressTriggered = false

            private val longPressRunnable = Runnable {
                if (!dragged) {
                    longPressTriggered = true
                    onLongPressSleep()
                }
            }

            override fun onTouch(v: android.view.View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        dragged = false
                        longPressTriggered = false
                        mainHandler.postDelayed(longPressRunnable, 650L)
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            dragged = true
                            mainHandler.removeCallbacks(longPressRunnable)
                            val maxX = (context.resources.displayMetrics.widthPixels - sizePx).coerceAtLeast(0)
                            val maxY = (context.resources.displayMetrics.heightPixels - sizePx).coerceAtLeast(0)
                            params.x = (startX + dx.toInt()).coerceIn(0, maxX)
                            params.y = (startY + dy.toInt()).coerceIn(0, maxY)
                            try {
                                windowManager.updateViewLayout(v, params)
                            } catch (_: Exception) {
                            }
                        }
                        return true
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        mainHandler.removeCallbacks(longPressRunnable)
                        if (dragged) {
                            prefs.edit().putInt(KEY_X, params.x).putInt(KEY_Y, params.y).apply()
                        } else if (!longPressTriggered && event.actionMasked == MotionEvent.ACTION_UP) {
                            openMainApp()
                        }
                        return true
                    }
                }
                return false
            }
        })

        try {
            windowManager.addView(view, params)
            catView = view
            layoutParams = params
            isShowing = true
            view.playEntranceAnimation()
            CutieeRuntimeState.update {
                it.copy(overlayPermissionGranted = true, overlayVisible = true)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach floating cat overlay", e)
            CutieeRuntimeState.update {
                it.copy(overlayVisible = false)
            }
        }
    }

    fun updateMood(mood: FloatingCatView.CatMood) {
        mainHandler.post {
            catView?.setMood(mood)
        }
    }

    fun pulseMouth(intensity: Float) {
        mainHandler.post {
            catView?.pulseMouthFromTts(intensity)
        }
    }

    fun sleepAndDismiss() {
        mainHandler.post {
            val view = catView ?: return@post
            if (!isShowing || isDismissing) return@post
            isDismissing = true
            view.playSleepAndDismiss {
                removeImmediately()
            }
        }
    }

    fun removeImmediately() {
        mainHandler.post {
            val view = catView
            catView = null
            layoutParams = null
            isShowing = false
            isDismissing = false
            if (view != null) {
                try {
                    windowManager.removeViewImmediate(view)
                } catch (_: Exception) {
                    try {
                        windowManager.removeView(view)
                    } catch (_: Exception) {
                    }
                }
            }
            CutieeRuntimeState.update { it.copy(overlayVisible = false) }
        }
    }

    private fun openMainApp() {
        try {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
