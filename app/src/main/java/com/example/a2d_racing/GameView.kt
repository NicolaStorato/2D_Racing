package com.example.a2d_racing

import android.content.Context
import android.graphics.*
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin

class GameView(context: Context, attrs: AttributeSet? = null) : View(context, attrs),
    SensorEventListener {

    private var carBitmap: Bitmap? = null
    private var trackBitmap: Bitmap? = null

    // POSIZIONE AUTO
    private var carX = 1000f
    private var carY = 900f
    private var carSpeed = 0f
    private var carAngle = 0f

    private var accelerate = false
    private var brake = false

    // CAMERA
    private var cameraX = 0f
    private var cameraY = 0f
    private val zoom = 2f

    // --- TIMER GIRO ---
    private var lapStartTime = System.currentTimeMillis()
    private var currentLapTime = 0L
    private var lastLapTime = 0L
    private var bestLapTime = Long.MAX_VALUE

    // --- TRAGUARDO (coordinate REALI date da te) ---
    // centro: X=1005–1015, Y=880–920
    // allargo leggermente per sicurezza
    private val finishXMin = 2763.75f
    private val finishXMax = 2791.25f
    private val finishYMin = 2420f
    private val finishYMax = 2530f

    private var alreadyCrossing = false

    private fun isCrossingFinish(): Boolean {
        return carX in finishXMin..finishXMax && carY in finishYMin..finishYMax
    }

    // SENSORI
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    init {
        sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
    }

    // --- SAFE BITMAP LOADING ---
    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        var width = options.outWidth
        var height = options.outHeight
        var inSampleSize = 1

        while (width / 2 >= reqWidth && height / 2 >= reqHeight) {
            width /= 2
            height /= 2
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun decodeScaledBitmap(resId: Int, reqWidth: Int, reqHeight: Int): Bitmap {
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true
        BitmapFactory.decodeResource(resources, resId, options)

        options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)
        options.inJustDecodeBounds = false
        options.inPreferredConfig = Bitmap.Config.RGB_565

        return BitmapFactory.decodeResource(resources, resId, options)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)

        val originalCar = BitmapFactory.decodeResource(resources, R.drawable.car)
        carBitmap = Bitmap.createScaledBitmap(originalCar, 30, 55, true)

        trackBitmap = decodeScaledBitmap(
            R.drawable.track,
            w * 2,
            h * 2
        )
        println("TRACK SIZE ---> ${trackBitmap?.width} x ${trackBitmap?.height}")
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val track = trackBitmap ?: return
        val car = carBitmap ?: return

        // CAMERA
        cameraX = carX - width / (2f * zoom)
        cameraY = carY - height / (2f * zoom)

        cameraX = cameraX.coerceIn(0f, track.width - width / zoom)
        cameraY = cameraY.coerceIn(0f, track.height - height / zoom)

        canvas.save()
        canvas.scale(zoom, zoom)
        canvas.translate(-cameraX, -cameraY)

        // DISEGNA PISTA
        canvas.drawBitmap(track, 0f, 0f, null)

        // --- VELOCITÀ ---
        if (accelerate) {
            carSpeed += 0.04f
        } else if (brake) {
            carSpeed -= 0.25f
        } else {
            carSpeed *= 0.995f  // rallenta più lentamente
        }

        carSpeed = carSpeed.coerceIn(-6f, 12f)

        // --- MOVIMENTO ---
        val rad = Math.toRadians(carAngle.toDouble())
        val dx = sin(rad) * carSpeed
        val dy = -cos(rad) * carSpeed

        carX += dx.toFloat()
        carY += dy.toFloat()

        carX = carX.coerceIn(0f, track.width.toFloat())
        carY = carY.coerceIn(0f, track.height.toFloat())

        // --- ROTAZIONE AUTO ---
        val matrix = Matrix().apply {
            postTranslate(-car.width / 2f, -car.height / 2f)
            postRotate(carAngle)
            postTranslate(carX, carY)
        }

        canvas.drawBitmap(car, matrix, null)

        // --- TIMER ---
        currentLapTime = System.currentTimeMillis() - lapStartTime

        // LOGICA TRAGUARDO
        if (isCrossingFinish()) {
            if (!alreadyCrossing) {
                if (currentLapTime > 20000) { // minimo 20s
                    lastLapTime = currentLapTime
                    if (lastLapTime < bestLapTime) bestLapTime = lastLapTime
                    lapStartTime = System.currentTimeMillis()
                }
                alreadyCrossing = true
            }
        } else {
            alreadyCrossing = false
        }

        // --- HUD (timer più bello e leggibile) ---
        val hudPaint = Paint().apply {
            color = Color.YELLOW
            textSize = 42f                // più piccolo e più elegante
            typeface = Typeface.MONOSPACE // stile cronometro
            isAntiAlias = true
            setShadowLayer(6f, 2f, 2f, Color.BLACK)  // ombra per leggibilità
        }

        // Funzione formatter tempi
        fun fmt(ms: Long): String {
            val m = ms / 60000
            val s = (ms % 60000) / 1000
            val ms2 = (ms % 1000) / 10
            return String.format("%02d:%02d.%02d", m, s, ms2)
        }

        canvas.drawText("Lap:  ${fmt(currentLapTime)}", cameraX + 40, cameraY + 70, hudPaint)
        canvas.drawText("Last: ${fmt(lastLapTime)}", cameraX + 40, cameraY + 130, hudPaint)
        if (bestLapTime < Long.MAX_VALUE)
            canvas.drawText("Best: ${fmt(bestLapTime)}", cameraX + 50, cameraY + 220, hudPaint)

        canvas.restore()
        invalidate()
    }

    // TOUCH
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                accelerate = event.x < width * 0.5f
                brake = event.x > width * 0.5f
            }
            MotionEvent.ACTION_UP -> {
                accelerate = false
                brake = false
            }
        }
        return true
    }

    // SENSORI
    private val steeringSensitivity = 2.0f

    override fun onSensorChanged(event: SensorEvent) {
        var tilt = event.values[1]

        // DEADZONE
        val deadzone = 0.5f
        if (abs(tilt) < deadzone) {
            tilt = 0f
        } else {
            tilt -= deadzone * sign(tilt)
        }

        // LIMITO MASSIMO 30°
        val maxTilt = 30f
        tilt = tilt.coerceIn(-maxTilt, maxTilt)

        // RIDUZIONE STERZO A VELOCITÀ ALTA
        val speedFactorHigh = 1f + (abs(carSpeed) * 0.35f)

        // RIDUZIONE STERZO A BASSE VELOCITÀ
        val lowSpeedFactor = (abs(carSpeed) / 6f).coerceIn(0.4f, 1f)

        if (abs(carSpeed) > 0.4f) {
            carAngle += (tilt * steeringSensitivity * lowSpeedFactor) / speedFactorHigh
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
